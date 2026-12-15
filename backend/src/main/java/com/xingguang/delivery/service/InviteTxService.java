package com.xingguang.delivery.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.xingguang.delivery.common.BizException;
import com.xingguang.delivery.entity.InviteCode;
import com.xingguang.delivery.entity.InviteRelation;
import com.xingguang.delivery.entity.InviteReward;
import com.xingguang.delivery.entity.InviteRule;
import com.xingguang.delivery.entity.Orders;
import com.xingguang.delivery.mapper.InviteCodeMapper;
import com.xingguang.delivery.mapper.InviteRelationMapper;
import com.xingguang.delivery.mapper.InviteRewardMapper;
import com.xingguang.delivery.mapper.InviteRuleMapper;
import com.xingguang.delivery.mapper.OrdersMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 邀请关系的写操作（SRS 4.6）：绑定、发奖、首单、回退。
 *
 * <p>所有方法都是「短事务」：绑定只写关系，发奖由 RewardService 逐笔独立事务完成。
 * 这样绑定成功但发奖失败时，关系仍然保留（状态 BOUND），后台可以对失败明细重试，
 * 不会出现「钱没发出去、关系也没记上」的静默丢失。
 *
 * <p>幂等由三处保证：
 * 1. 绑定：invite_relation.uk_invitee
 * 2. 发奖：invite_reward.uk_relation_rule_user
 * 3. 回退：relation.status == REVOKED 直接短路
 */
@Service
public class InviteTxService {

    private static final Logger log = LoggerFactory.getLogger(InviteTxService.class);

    public static final String RULE_REGISTER = "REGISTER_REWARD";
    public static final String RULE_FIRST_ORDER = "FIRST_ORDER_REWARD";

    private final InviteCodeMapper codeMapper;
    private final InviteRelationMapper relationMapper;
    private final InviteRuleMapper ruleMapper;
    private final InviteRewardMapper rewardMapper;
    private final OrdersMapper ordersMapper;
    private final InviteRewardService rewardService;
    private final MilestoneService milestoneService;

    public InviteTxService(InviteCodeMapper codeMapper, InviteRelationMapper relationMapper,
                           InviteRuleMapper ruleMapper, InviteRewardMapper rewardMapper,
                           OrdersMapper ordersMapper, InviteRewardService rewardService,
                           MilestoneService milestoneService) {
        this.codeMapper = codeMapper;
        this.relationMapper = relationMapper;
        this.ruleMapper = ruleMapper;
        this.rewardMapper = rewardMapper;
        this.ordersMapper = ordersMapper;
        this.rewardService = rewardService;
        this.milestoneService = milestoneService;
    }

    /**
     * 绑定邀请关系（注册时或注册后补绑）。
     *
     * <p>以下情况一律返回 null 而不是抛异常——邀请失败不应阻断注册：
     * 码为空/不存在、自邀请、已绑定过、并发冲突。
     *
     * @return 新建的关系；未绑定返回 null
     */
    @Transactional(rollbackFor = Exception.class)
    public InviteRelation bind(long inviteeId, String rawCode, String source, String registerIp) {
        String code = rawCode == null ? "" : rawCode.trim().toUpperCase(Locale.ROOT);
        if (code.isEmpty()) {
            return null;
        }
        InviteCode ic = codeMapper.selectOne(Wrappers.<InviteCode>lambdaQuery()
                .eq(InviteCode::getCode, code));
        if (ic == null || ic.getUserId() == null) {
            return null;
        }
        // 自邀请：用自己的码绑定自己
        if (ic.getUserId() == inviteeId) {
            return null;
        }
        // 重复邀请：一个被邀请人只能绑定一次，后来者不覆盖
        if (relationMapper.selectCount(Wrappers.<InviteRelation>lambdaQuery()
                .eq(InviteRelation::getInviteeId, inviteeId)) > 0) {
            return null;
        }

        InviteRelation rel = new InviteRelation();
        rel.setInviterId(ic.getUserId());
        rel.setInviteeId(inviteeId);
        rel.setInviteCode(code);
        rel.setBindSource(source);
        rel.setRegisterIp(registerIp);
        rel.setStatus("BOUND");
        try {
            relationMapper.insert(rel);
        } catch (DuplicateKeyException e) {
            // 并发绑定：另一个请求已经写入，保持先到的那条
            return null;
        }

        // 邀请人累计人数 +1：只做展示冗余，准确值仍以关系表统计为准
        ic.setInviteCount((ic.getInviteCount() == null ? 0 : ic.getInviteCount()) + 1);
        codeMapper.updateById(ic);
        return rel;
    }

    /** 按关系 + 规则发奖；重复调用只补状态不重复发钱。 */
    @Transactional(rollbackFor = Exception.class)
    public void grantForRelation(long relationId, String ruleKey) {
        InviteRelation rel = relationMapper.selectById(relationId);
        if (rel == null || "REVOKED".equals(rel.getStatus())) {
            return;
        }
        InviteRule rule = ruleMapper.selectOne(Wrappers.<InviteRule>lambdaQuery()
                .eq(InviteRule::getRuleKey, ruleKey)
                .eq(InviteRule::getEnabled, 1));
        if (rule == null) {
            // 规则被关闭：保持 BOUND，运营重新开启后可由后台重试
            return;
        }
        doGrant(rel, rule);

        // 阶梯检查放在发奖事务内：与注册奖励共用同一事务更新邀请人余额，
        // 既避免新事务看不到刚建立的关系（滞后一次），也避免两笔事务争同一行锁。
        try {
            milestoneService.checkAndGrant(rel.getInviterId());
        } catch (Exception e) {
            log.warn("[邀请] 阶梯奖励检查失败 inviter={} err={}", rel.getInviterId(), e.getMessage());
        }
    }

    /**
     * 首单完成钩子：只在该用户「恰好第一笔完成订单」时触发。
     *
     * <p>由 OrderService 在事务提交后调用（afterCommit），
     * 因此这里能查到刚提交的 COMPLETED 订单。
     */
    @Transactional(rollbackFor = Exception.class)
    public void onOrderCompleted(long userId, String orderNo) {
        InviteRelation rel = relationMapper.selectOne(Wrappers.<InviteRelation>lambdaQuery()
                .eq(InviteRelation::getInviteeId, userId));
        if (rel == null || "REVOKED".equals(rel.getStatus())) {
            return;
        }
        long completed = ordersMapper.selectCount(Wrappers.<Orders>lambdaQuery()
                .eq(Orders::getUserId, userId)
                .eq(Orders::getStatus, "COMPLETED")
                .eq(Orders::getDeleted, 0));
        if (completed != 1) {
            // 不是首单，或并发下已有多单，都不再触发；即使误触发，唯一键也会挡住
            return;
        }
        InviteRule rule = ruleMapper.selectOne(Wrappers.<InviteRule>lambdaQuery()
                .eq(InviteRule::getRuleKey, RULE_FIRST_ORDER)
                .eq(InviteRule::getEnabled, 1));
        if (rule == null) {
            return;
        }
        doGrant(rel, rule);
    }

    /**
     * 违规回退：关系置 REVOKED，逐笔扣回已发放奖励。
     *
     * <p>逐笔调用 RewardService.revoke（独立事务），单笔扣回失败不影响其它笔；
     * 已回退过的关系直接返回，重复点击不会二次扣钱。
     */
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> revokeRelation(long relationId, String reason) {
        InviteRelation rel = relationMapper.selectById(relationId);
        if (rel == null) {
            throw new BizException(10001, "邀请关系不存在");
        }
        if ("REVOKED".equals(rel.getStatus())) {
            Map<String, Object> again = new LinkedHashMap<>();
            again.put("alreadyRevoked", true);
            again.put("revokedCount", 0);
            again.put("revokedAmount", 0);
            return again;
        }

        List<InviteReward> granted = rewardMapper.selectList(Wrappers.<InviteReward>lambdaQuery()
                .eq(InviteReward::getRelationId, relationId)
                .eq(InviteReward::getStatus, "GRANTED"));
        int total = 0;
        for (InviteReward r : granted) {
            total += rewardService.revoke(r.getId(), reason);
        }

        rel.setStatus("REVOKED");
        rel.setRevokeAt(LocalDateTime.now());
        rel.setRevokeReason(reason);
        relationMapper.updateById(rel);
        // 回退后重算阶梯：不再达标的阶梯奖励也要扣回，防止刷够人数再回退
        milestoneService.revokeIfBelow(rel.getInviterId());

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("alreadyRevoked", false);
        result.put("revokedCount", granted.size());
        result.put("revokedAmount", total);
        return result;
    }

    /** 发奖核心：邀请人受上限约束，被邀请人一次性发放不受上限影响。 */
    private void doGrant(InviteRelation rel, InviteRule rule) {
        long existing = rewardMapper.selectCount(Wrappers.<InviteReward>lambdaQuery()
                .eq(InviteReward::getRelationId, rel.getId())
                .eq(InviteReward::getRuleKey, rule.getRuleKey()));
        if (existing == 0) {
            String limit = checkLimit(rel.getInviterId(), rule);
            if (limit != null) {
                rewardService.skip(rel.getId(), rule.getRuleKey(), rel.getInviterId(),
                        "INVITER", rule.getInviterReward(), limit);
            } else {
                rewardService.grant(rel.getId(), rule.getRuleKey(), rel.getInviterId(),
                        "INVITER", rule.getInviterReward());
            }
            rewardService.grant(rel.getId(), rule.getRuleKey(), rel.getInviteeId(),
                    "INVITEE", rule.getInviteeReward());
        }
        if (!"REVOKED".equals(rel.getStatus())) {
            rel.setStatus("REWARDED");
            rel.setRewardAt(LocalDateTime.now());
            relationMapper.updateById(rel);
        }
    }

    /** 上限检查：只统计已到账的邀请人奖励，SKIPPED / FAILED 不占额度。 */
    private String checkLimit(long inviterId, InviteRule rule) {
        if (rule.getDailyLimit() != null && rule.getDailyLimit() > 0) {
            long today = rewardMapper.selectCount(Wrappers.<InviteReward>lambdaQuery()
                    .eq(InviteReward::getUserId, inviterId)
                    .eq(InviteReward::getRuleKey, rule.getRuleKey())
                    .eq(InviteReward::getRole, "INVITER")
                    .eq(InviteReward::getStatus, "GRANTED")
                    .ge(InviteReward::getGrantAt, LocalDate.now().atStartOfDay()));
            if (today >= rule.getDailyLimit()) {
                return "邀请人今日奖励已达上限（" + rule.getDailyLimit() + " 次）";
            }
        }
        if (rule.getTotalLimit() != null && rule.getTotalLimit() > 0) {
            long total = rewardMapper.selectCount(Wrappers.<InviteReward>lambdaQuery()
                    .eq(InviteReward::getUserId, inviterId)
                    .eq(InviteReward::getRuleKey, rule.getRuleKey())
                    .eq(InviteReward::getRole, "INVITER")
                    .eq(InviteReward::getStatus, "GRANTED"));
            if (total >= rule.getTotalLimit()) {
                return "邀请人累计奖励已达上限（" + rule.getTotalLimit() + " 次）";
            }
        }
        return null;
    }
}
