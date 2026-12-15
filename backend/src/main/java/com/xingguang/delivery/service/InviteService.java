package com.xingguang.delivery.service;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.xingguang.delivery.common.BizException;
import com.xingguang.delivery.common.PageResult;
import com.xingguang.delivery.entity.AppUser;
import com.xingguang.delivery.entity.InviteCode;
import com.xingguang.delivery.entity.InviteRelation;
import com.xingguang.delivery.entity.InviteReward;
import com.xingguang.delivery.entity.InviteRule;
import com.xingguang.delivery.entity.Orders;
import com.xingguang.delivery.mapper.AppUserMapper;
import com.xingguang.delivery.mapper.InviteCodeMapper;
import com.xingguang.delivery.mapper.InviteRelationMapper;
import com.xingguang.delivery.mapper.InviteRewardMapper;
import com.xingguang.delivery.mapper.InviteRuleMapper;
import com.xingguang.delivery.mapper.OrdersMapper;
import com.xingguang.delivery.vo.InviteRelationVO;
import com.xingguang.delivery.vo.InviteRewardVO;
import com.xingguang.delivery.vo.InviteRuleVO;
import com.xingguang.delivery.vo.InviteSummaryVO;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.security.SecureRandom;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 邀请有礼（SRS 4.6）：查询与入口编排。
 *
 * <p>写操作全部委托给 {@link InviteTxService}，保证事务边界清晰：
 * 注册/订单链路只调用本类的 afterRegister / afterOrderCompleted，
 * 这两个方法内部吞掉邀请相关的异常——邀请是增值能力，不能反过来把注册和下单搞失败。
 */
@Service
public class InviteService {

    private static final Logger log = LoggerFactory.getLogger(InviteService.class);

    /** 去掉 I/O/0/1，避免口头或手抄时认错 */
    private static final char[] ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789".toCharArray();
    private static final int CODE_LENGTH = 8;
    private static final SecureRandom RANDOM = new SecureRandom();

    private final InviteCodeMapper codeMapper;
    private final InviteRelationMapper relationMapper;
    private final InviteRewardMapper rewardMapper;
    private final InviteRuleMapper ruleMapper;
    private final AppUserMapper userMapper;
    private final OrdersMapper ordersMapper;
    private final InviteTxService txService;
    private final MilestoneService milestoneService;

    public InviteService(InviteCodeMapper codeMapper, InviteRelationMapper relationMapper,
                         InviteRewardMapper rewardMapper, InviteRuleMapper ruleMapper,
                         AppUserMapper userMapper, OrdersMapper ordersMapper,
                         InviteTxService txService, MilestoneService milestoneService) {
        this.codeMapper = codeMapper;
        this.relationMapper = relationMapper;
        this.rewardMapper = rewardMapper;
        this.ruleMapper = ruleMapper;
        this.userMapper = userMapper;
        this.ordersMapper = ordersMapper;
        this.txService = txService;
        this.milestoneService = milestoneService;
    }

    /* ------------------------------ 邀请码 ------------------------------ */

    /** 取我的邀请码，没有则生成；并发或码冲突时重试。 */
    public InviteCode getOrCreateCode(long userId) {
        InviteCode exist = codeMapper.selectOne(Wrappers.<InviteCode>lambdaQuery()
                .eq(InviteCode::getUserId, userId));
        if (exist != null) {
            return exist;
        }
        for (int i = 0; i < 5; i++) {
            InviteCode row = new InviteCode();
            row.setUserId(userId);
            row.setCode(randomCode());
            row.setInviteCount(0);
            try {
                codeMapper.insert(row);
                return row;
            } catch (DuplicateKeyException e) {
                // 可能是并发下同一用户已被创建，也可能撞了别人的码
                InviteCode again = codeMapper.selectOne(Wrappers.<InviteCode>lambdaQuery()
                        .eq(InviteCode::getUserId, userId));
                if (again != null) {
                    return again;
                }
            }
        }
        throw new BizException(50000, "邀请码生成失败，请稍后重试");
    }

    private String randomCode() {
        StringBuilder sb = new StringBuilder(CODE_LENGTH);
        for (int i = 0; i < CODE_LENGTH; i++) {
            sb.append(ALPHABET[RANDOM.nextInt(ALPHABET.length)]);
        }
        return sb.toString();
    }

    /** 公开校验：注册页实时提示用，不返回邀请人 id 等敏感信息。 */
    public Map<String, Object> validateCode(String raw) {
        String code = raw == null ? "" : raw.trim().toUpperCase(Locale.ROOT);
        Map<String, Object> r = new LinkedHashMap<>();
        if (code.isEmpty()) {
            r.put("valid", false);
            r.put("reason", "请输入邀请码");
            return r;
        }
        InviteCode ic = codeMapper.selectOne(Wrappers.<InviteCode>lambdaQuery()
                .eq(InviteCode::getCode, code));
        if (ic == null) {
            r.put("valid", false);
            r.put("reason", "邀请码不存在，请核对后重试");
            return r;
        }
        AppUser inviter = userMapper.selectById(ic.getUserId());
        if (inviter == null || (inviter.getDeleted() != null && inviter.getDeleted() == 1)) {
            r.put("valid", false);
            r.put("reason", "邀请人账号已注销");
            return r;
        }
        r.put("valid", true);
        r.put("code", code);
        r.put("inviterName", maskName(inviter.getNickname()));
        return r;
    }

    /* ------------------------------ 概览 ------------------------------ */

    public InviteSummaryVO summary(long userId) {
        InviteCode ic = getOrCreateCode(userId);

        List<InviteRelation> rels = relationMapper.selectList(Wrappers.<InviteRelation>lambdaQuery()
                .eq(InviteRelation::getInviterId, userId));
        int invited = rels.size();
        int rewarded = (int) rels.stream().filter(r -> "REWARDED".equals(r.getStatus())).count();
        int bound = (int) rels.stream().filter(r -> "BOUND".equals(r.getStatus())).count();
        int revoked = (int) rels.stream().filter(r -> "REVOKED".equals(r.getStatus())).count();

        List<InviteReward> rewards = rewardMapper.selectList(Wrappers.<InviteReward>lambdaQuery()
                .eq(InviteReward::getUserId, userId));
        int totalReward = 0;
        int pendingReward = 0;
        int revokedReward = 0;
        for (InviteReward r : rewards) {
            int amount = r.getAmount() == null ? 0 : r.getAmount();
            if ("GRANTED".equals(r.getStatus())) {
                totalReward += amount;
            } else if ("PENDING".equals(r.getStatus()) || "FAILED".equals(r.getStatus())) {
                pendingReward += amount;
            } else if ("REVOKED".equals(r.getStatus())) {
                revokedReward += r.getRevokedAmount() == null ? 0 : r.getRevokedAmount();
            }
        }

        List<InviteRule> rules = ruleMapper.selectList(Wrappers.<InviteRule>lambdaQuery()
                .eq(InviteRule::getEnabled, 1)
                .orderByAsc(InviteRule::getId));

        InviteSummaryVO vo = new InviteSummaryVO();
        vo.setCode(ic.getCode());
        // 相对路径，前端用 location.origin 拼完整链接，换域名不用改配置
        vo.setInviteLink("/#/register?invite=" + ic.getCode());
        vo.setInvitedCount(invited);
        vo.setRewardedCount(rewarded);
        vo.setBoundCount(bound);
        vo.setRevokedCount(revoked);
        vo.setTotalReward(totalReward);
        vo.setPendingReward(pendingReward);
        vo.setRevokedReward(revokedReward);
        vo.setDailyRemain(dailyRemain(userId, rules));
        vo.setRules(rules.stream().map(this::toRuleVO).collect(Collectors.toList()));
        return vo;
    }

    /** 今日剩余可获奖励次数：以注册规则为准，-1 表示不限。 */
    private int dailyRemain(long userId, List<InviteRule> rules) {
        InviteRule reg = rules.stream()
                .filter(r -> InviteTxService.RULE_REGISTER.equals(r.getRuleKey()))
                .findFirst().orElse(null);
        if (reg == null || reg.getDailyLimit() == null || reg.getDailyLimit() <= 0) {
            return -1;
        }
        long today = rewardMapper.selectCount(Wrappers.<InviteReward>lambdaQuery()
                .eq(InviteReward::getUserId, userId)
                .eq(InviteReward::getRuleKey, reg.getRuleKey())
                .eq(InviteReward::getRole, "INVITER")
                .eq(InviteReward::getStatus, "GRANTED")
                .ge(InviteReward::getGrantAt, LocalDate.now().atStartOfDay()));
        return Math.max(0, reg.getDailyLimit() - (int) today);
    }

    /* ------------------------------ 记录与明细 ------------------------------ */

    public PageResult<InviteRelationVO> relations(long userId, String status, Long pageNum, Long pageSize) {
        long pn = PageResult.normalizePageNum(pageNum);
        long ps = PageResult.normalizePageSize(pageSize);
        var q = Wrappers.<InviteRelation>lambdaQuery()
                .eq(InviteRelation::getInviterId, userId)
                .orderByDesc(InviteRelation::getCreatedAt);
        String st = status == null ? "" : status.trim().toUpperCase(Locale.ROOT);
        if (!st.isEmpty() && !"ALL".equals(st)) {
            q.eq(InviteRelation::getStatus, st);
        }
        IPage<InviteRelation> page = relationMapper.selectPage(new Page<>(pn, ps), q);

        List<Long> inviteeIds = page.getRecords().stream()
                .map(InviteRelation::getInviteeId).collect(Collectors.toList());
        Map<Long, AppUser> users = inviteeIds.isEmpty()
                ? Collections.emptyMap()
                : userMapper.selectBatchIds(inviteeIds).stream()
                        .collect(Collectors.toMap(AppUser::getId, Function.identity(), (a, b) -> a));

        List<Long> relationIds = page.getRecords().stream()
                .map(InviteRelation::getId).collect(Collectors.toList());
        Map<Long, List<InviteReward>> rewardMap = relationIds.isEmpty()
                ? Collections.emptyMap()
                : rewardMapper.selectList(Wrappers.<InviteReward>lambdaQuery()
                        .in(InviteReward::getRelationId, relationIds))
                        .stream().collect(Collectors.groupingBy(InviteReward::getRelationId));

        List<InviteRelationVO> list = new ArrayList<>();
        for (InviteRelation rel : page.getRecords()) {
            InviteRelationVO vo = new InviteRelationVO();
            vo.setId(rel.getId());
            vo.setInviterId(rel.getInviterId());
            vo.setInviteeId(rel.getInviteeId());
            AppUser invitee = users.get(rel.getInviteeId());
            vo.setInviteeName(maskName(invitee == null ? null : invitee.getNickname()));
            vo.setInviteCode(rel.getInviteCode());
            vo.setBindSource(rel.getBindSource());
            vo.setStatus(rel.getStatus());
            vo.setStatusLabel(statusLabel(rel.getStatus()));
            int inviterAmt = 0;
            int inviteeAmt = 0;
            for (InviteReward r : rewardMap.getOrDefault(rel.getId(), Collections.emptyList())) {
                if (!"GRANTED".equals(r.getStatus())) {
                    continue;
                }
                if ("INVITER".equals(r.getRole())) {
                    inviterAmt += r.getAmount() == null ? 0 : r.getAmount();
                } else {
                    inviteeAmt += r.getAmount() == null ? 0 : r.getAmount();
                }
            }
            vo.setInviterReward(inviterAmt);
            vo.setInviteeReward(inviteeAmt);
            vo.setCreatedAt(rel.getCreatedAt());
            vo.setRewardAt(rel.getRewardAt());
            vo.setRevokeReason(rel.getRevokeReason());
            list.add(vo);
        }
        return PageResult.of(page.getTotal(), pn, ps, list);
    }

    public List<InviteRewardVO> rewards(long userId, String status) {
        var q = Wrappers.<InviteReward>lambdaQuery()
                .eq(InviteReward::getUserId, userId)
                .orderByDesc(InviteReward::getCreatedAt)
                .last("LIMIT 100");
        String st = status == null ? "" : status.trim().toUpperCase(Locale.ROOT);
        if (!st.isEmpty() && !"ALL".equals(st)) {
            q.eq(InviteReward::getStatus, st);
        }
        List<InviteReward> list = rewardMapper.selectList(q);
        if (list.isEmpty()) {
            return Collections.emptyList();
        }

        Map<String, String> ruleNames = ruleMapper.selectList(Wrappers.<InviteRule>lambdaQuery())
                .stream().collect(Collectors.toMap(InviteRule::getRuleKey, InviteRule::getName, (a, b) -> a));

        List<Long> relationIds = list.stream().map(InviteReward::getRelationId).distinct()
                .collect(Collectors.toList());
        Map<Long, InviteRelation> relations = relationMapper.selectBatchIds(relationIds).stream()
                .collect(Collectors.toMap(InviteRelation::getId, Function.identity(), (a, b) -> a));
        List<Long> inviteeIds = relations.values().stream().map(InviteRelation::getInviteeId).distinct()
                .collect(Collectors.toList());
        Map<Long, AppUser> users = inviteeIds.isEmpty()
                ? Collections.emptyMap()
                : userMapper.selectBatchIds(inviteeIds).stream()
                        .collect(Collectors.toMap(AppUser::getId, Function.identity(), (a, b) -> a));

        List<InviteRewardVO> out = new ArrayList<>();
        for (InviteReward r : list) {
            InviteRewardVO vo = new InviteRewardVO();
            vo.setId(r.getId());
            vo.setRelationId(r.getRelationId());
            vo.setRuleKey(r.getRuleKey());
            vo.setRuleName(ruleNames.getOrDefault(r.getRuleKey(), r.getRuleKey()));
            vo.setRole(r.getRole());
            vo.setRoleLabel("INVITER".equals(r.getRole()) ? "邀请人" : "好友");
            vo.setAmount(r.getAmount());
            vo.setStatus(r.getStatus());
            vo.setStatusLabel(statusLabel(r.getStatus()));
            vo.setFailReason(r.getFailReason());
            vo.setRevokedAmount(r.getRevokedAmount());
            vo.setGrantAt(r.getGrantAt());
            vo.setCreatedAt(r.getCreatedAt());
            InviteRelation rel = relations.get(r.getRelationId());
            if (rel != null) {
                AppUser friend = users.get(rel.getInviteeId());
                vo.setFriendName(maskName(friend == null ? null : friend.getNickname()));
            }
            out.add(vo);
        }
        return out;
    }

    /* ------------------------------ 入口编排 ------------------------------ */

    /**
     * 补绑邀请码：注册时没填的兜底入口。
     *
     * <p>限制三道，防止老用户被「事后补绑」套奖励：
     * 1. 只能绑一次（关系表已有记录直接拒绝）
     * 2. 注册 7 天内
     * 3. 没有已完成订单（防止下完单再补绑骗首单奖励）
     *
     * <p>自邀请在这里会返回「邀请码无效…」——bind 内部统一拦截，不单独暴露原因，
     * 避免被用来探测某个码属于谁。
     */
    public Map<String, Object> bindManually(long userId, String rawCode, String registerIp) {
        if (relationMapper.selectCount(Wrappers.<InviteRelation>lambdaQuery()
                .eq(InviteRelation::getInviteeId, userId)) > 0) {
            throw new BizException(10001, "已绑定过邀请关系，不能重复绑定");
        }
        AppUser u = userMapper.selectById(userId);
        if (u == null) {
            throw new BizException(10001, "用户不存在");
        }
        if (u.getCreatedAt() != null && u.getCreatedAt().isBefore(LocalDateTime.now().minusDays(7))) {
            throw new BizException(10001, "注册超过 7 天，无法补绑邀请码");
        }
        long completed = ordersMapper.selectCount(Wrappers.<Orders>lambdaQuery()
                .eq(Orders::getUserId, userId)
                .eq(Orders::getStatus, "COMPLETED")
                .eq(Orders::getDeleted, 0));
        if (completed > 0) {
            throw new BizException(10001, "已有完成订单，无法补绑邀请码");
        }

        InviteRelation rel = txService.bind(userId, rawCode, "MANUAL", registerIp);
        if (rel == null) {
            throw new BizException(10001, "邀请码无效、已绑定过或不能邀请自己");
        }
        txService.grantForRelation(rel.getId(), InviteTxService.RULE_REGISTER);
        milestoneService.checkAndGrant(rel.getInviterId());

        Map<String, Object> r = new LinkedHashMap<>();
        r.put("relationId", rel.getId());
        r.put("inviterId", rel.getInviterId());
        r.put("code", rel.getInviteCode());
        return r;
    }

    /**
     * 注册成功后的入口：绑定 + 发注册奖励。
     *
     * <p>必须等注册事务提交后再执行：注册方法是 @Transactional，
     * 若在同一事务内绑定，唯一键冲突等 SQL 异常会把事务标记 rollback-only，
     * 即使外面 catch 住，提交时仍会抛 UnexpectedRollbackException，注册反而失败。
     * 放到 afterCommit 后，绑定与发奖各自独立事务，注册无论如何都不受影响。
     */
    public void afterRegister(long userId, String inviteCode, String registerIp) {
        if (inviteCode == null || inviteCode.isBlank()) {
            return;
        }
        Runnable task = () -> {
            try {
                InviteRelation rel = txService.bind(userId, inviteCode, "REGISTER", registerIp);
                if (rel != null) {
                    txService.grantForRelation(rel.getId(), InviteTxService.RULE_REGISTER);
                    // 阶梯奖励：新绑定可能让邀请人跨过门槛
                    milestoneService.checkAndGrant(rel.getInviterId());
                }
            } catch (Exception e) {
                log.warn("[邀请] 注册绑定失败 userId={} code={} err={}", userId, inviteCode, e.getMessage());
            }
        };
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    task.run();
                }
            });
        } else {
            task.run();
        }
    }

    /**
     * 订单完成后的入口：首单奖励。
     *
     * <p>必须等订单事务提交后再执行，否则新事务读不到刚更新的 COMPLETED 状态。
     * 有活动事务就注册 afterCommit，没有则直接执行。
     */
    public void afterOrderCompleted(long userId, String orderNo) {
        Runnable task = () -> {
            try {
                txService.onOrderCompleted(userId, orderNo);
            } catch (Exception e) {
                log.warn("[邀请] 首单奖励处理失败 userId={} orderNo={} err={}", userId, orderNo, e.getMessage());
            }
        };
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    task.run();
                }
            });
        } else {
            task.run();
        }
    }

    /* ------------------------------ 工具 ------------------------------ */

    private InviteRuleVO toRuleVO(InviteRule r) {
        InviteRuleVO vo = new InviteRuleVO();
        vo.setId(r.getId());
        vo.setRuleKey(r.getRuleKey());
        vo.setName(r.getName());
        vo.setTriggerType(r.getTriggerType());
        vo.setTriggerLabel("REGISTER".equals(r.getTriggerType()) ? "好友注册" : "好友首单");
        vo.setInviterReward(r.getInviterReward());
        vo.setInviteeReward(r.getInviteeReward());
        vo.setDailyLimit(r.getDailyLimit());
        vo.setTotalLimit(r.getTotalLimit());
        vo.setEnabled(r.getEnabled() != null && r.getEnabled() == 1);
        return vo;
    }

    /** 昵称脱敏：保留首字符，其余用 ***；空昵称回落到「星光用户」 */
    private String maskName(String nickname) {
        if (nickname == null || nickname.isBlank()) {
            return "星光用户";
        }
        String n = nickname.trim();
        if (n.length() <= 1) {
            return n + "***";
        }
        return n.charAt(0) + "***";
    }

    public static String statusLabel(String status) {
        if (status == null) {
            return "未知";
        }
        return switch (status) {
            case "BOUND" -> "待发放";
            case "REWARDED" -> "已发放";
            case "REVOKED" -> "已回退";
            case "INVALID" -> "无效";
            case "PENDING" -> "处理中";
            case "GRANTED" -> "已到账";
            case "FAILED" -> "发放失败";
            case "SKIPPED" -> "已跳过";
            default -> status;
        };
    }
}
