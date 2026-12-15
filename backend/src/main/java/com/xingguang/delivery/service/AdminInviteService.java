package com.xingguang.delivery.service;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.xingguang.delivery.common.BizException;
import com.xingguang.delivery.common.PageResult;
import com.xingguang.delivery.entity.AppUser;
import com.xingguang.delivery.entity.InviteRelation;
import com.xingguang.delivery.entity.InviteReward;
import com.xingguang.delivery.entity.InviteRule;
import com.xingguang.delivery.mapper.AppUserMapper;
import com.xingguang.delivery.mapper.InviteRelationMapper;
import com.xingguang.delivery.mapper.InviteRewardMapper;
import com.xingguang.delivery.mapper.InviteRuleMapper;
import com.xingguang.delivery.vo.InviteRewardVO;
import com.xingguang.delivery.vo.InviteRuleVO;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 邀请有礼 · 运营后台（SRS 4.6）：规则配置、关系风控、奖励重试与统计。
 *
 * <p>后台是「配置 + 兜底」的角色：
 * · 规则金额与上限可调，改完立即对新触发生效，不改历史已发记录；
 * · 关系列表提供违规回退入口，回退按当前余额实际扣回；
 * · 发放失败的明细可单笔重试，不影响其它人。
 */
@Service
public class AdminInviteService {

    /** 单笔奖励上限 1000 元，防止运营误配成 100000 元 */
    private static final int MAX_REWARD_FEN = 100000;

    private final InviteRuleMapper ruleMapper;
    private final InviteRelationMapper relationMapper;
    private final InviteRewardMapper rewardMapper;
    private final AppUserMapper userMapper;
    private final InviteRewardService rewardService;
    private final InviteTxService txService;

    public AdminInviteService(InviteRuleMapper ruleMapper, InviteRelationMapper relationMapper,
                              InviteRewardMapper rewardMapper, AppUserMapper userMapper,
                              InviteRewardService rewardService, InviteTxService txService) {
        this.ruleMapper = ruleMapper;
        this.relationMapper = relationMapper;
        this.rewardMapper = rewardMapper;
        this.userMapper = userMapper;
        this.rewardService = rewardService;
        this.txService = txService;
    }

    /* ------------------------------ 规则 ------------------------------ */

    public List<InviteRuleVO> rules() {
        return ruleMapper.selectList(Wrappers.<InviteRule>lambdaQuery().orderByAsc(InviteRule::getId))
                .stream().map(this::toRuleVO).collect(Collectors.toList());
    }

    /** 更新规则：只改允许的字段，金额与上限做范围校验。 */
    public InviteRuleVO updateRule(long id, Map<String, Object> body) {
        InviteRule r = ruleMapper.selectById(id);
        if (r == null) {
            throw new BizException(10001, "规则不存在");
        }
        if (body.containsKey("name")) {
            String name = str(body.get("name"));
            if (!name.isEmpty()) {
                if (name.length() > 64) {
                    throw new BizException(10001, "规则名称最多 64 字");
                }
                r.setName(name);
            }
        }
        if (body.containsKey("inviterReward")) {
            r.setInviterReward(intInRange(body.get("inviterReward"), 0, MAX_REWARD_FEN, "邀请人奖励"));
        }
        if (body.containsKey("inviteeReward")) {
            r.setInviteeReward(intInRange(body.get("inviteeReward"), 0, MAX_REWARD_FEN, "被邀请人奖励"));
        }
        if (body.containsKey("dailyLimit")) {
            r.setDailyLimit(intInRange(body.get("dailyLimit"), 0, 10000, "每日上限"));
        }
        if (body.containsKey("totalLimit")) {
            r.setTotalLimit(intInRange(body.get("totalLimit"), 0, 100000, "累计上限"));
        }
        if (body.containsKey("enabled")) {
            r.setEnabled(intInRange(body.get("enabled"), 0, 1, "启用状态"));
        }
        ruleMapper.updateById(r);
        return toRuleVO(r);
    }

    /* ------------------------------ 关系 ------------------------------ */

    public PageResult<Map<String, Object>> relations(String status, String keyword,
                                                     Long pageNum, Long pageSize) {
        long pn = PageResult.normalizePageNum(pageNum);
        long ps = PageResult.normalizePageSize(pageSize);
        var q = Wrappers.<InviteRelation>lambdaQuery().orderByDesc(InviteRelation::getCreatedAt);
        String st = status == null ? "" : status.trim().toUpperCase(Locale.ROOT);
        if (!st.isEmpty() && !"ALL".equals(st)) {
            q.eq(InviteRelation::getStatus, st);
        }
        String kw = keyword == null ? "" : keyword.trim();
        if (!kw.isEmpty()) {
            // 昵称搜索先转成用户 id 集合；邀请码单独匹配
            List<Long> uidHits = userMapper.selectList(Wrappers.<AppUser>lambdaQuery()
                            .select(AppUser::getId)
                            .like(AppUser::getNickname, kw))
                    .stream().map(AppUser::getId).collect(Collectors.toList());
            q.and(w -> {
                w.like(InviteRelation::getInviteCode, kw);
                if (!uidHits.isEmpty()) {
                    w.or().in(InviteRelation::getInviterId, uidHits)
                            .or().in(InviteRelation::getInviteeId, uidHits);
                }
            });
        }

        IPage<InviteRelation> page = relationMapper.selectPage(new Page<>(pn, ps), q);
        List<InviteRelation> records = page.getRecords();
        if (records.isEmpty()) {
            return PageResult.of(page.getTotal(), pn, ps, Collections.emptyList());
        }

        List<Long> userIds = new ArrayList<>();
        for (InviteRelation r : records) {
            userIds.add(r.getInviterId());
        }
        for (InviteRelation r : records) {
            userIds.add(r.getInviteeId());
        }
        Map<Long, AppUser> users = userMapper.selectBatchIds(userIds.stream().distinct().collect(Collectors.toList()))
                .stream().collect(Collectors.toMap(AppUser::getId, Function.identity(), (a, b) -> a));

        List<Long> relIds = records.stream().map(InviteRelation::getId).collect(Collectors.toList());
        Map<Long, List<InviteReward>> rewardMap = rewardMapper.selectList(Wrappers.<InviteReward>lambdaQuery()
                        .in(InviteReward::getRelationId, relIds))
                .stream().collect(Collectors.groupingBy(InviteReward::getRelationId));

        List<Map<String, Object>> list = new ArrayList<>();
        for (InviteRelation r : records) {
            int inviterAmt = 0;
            int inviteeAmt = 0;
            for (InviteReward rw : rewardMap.getOrDefault(r.getId(), Collections.emptyList())) {
                if (!"GRANTED".equals(rw.getStatus())) {
                    continue;
                }
                if ("INVITER".equals(rw.getRole())) {
                    inviterAmt += rw.getAmount() == null ? 0 : rw.getAmount();
                } else {
                    inviteeAmt += rw.getAmount() == null ? 0 : rw.getAmount();
                }
            }
            AppUser inviter = users.get(r.getInviterId());
            AppUser invitee = users.get(r.getInviteeId());
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("id", r.getId());
            row.put("inviterId", r.getInviterId());
            row.put("inviterName", inviter == null ? "已注销" : inviter.getNickname());
            row.put("inviteeId", r.getInviteeId());
            row.put("inviteeName", invitee == null ? "已注销" : invitee.getNickname());
            row.put("inviteCode", r.getInviteCode());
            row.put("registerIp", r.getRegisterIp() == null ? "" : r.getRegisterIp());
            row.put("bindSource", r.getBindSource());
            row.put("status", r.getStatus());
            row.put("statusLabel", InviteService.statusLabel(r.getStatus()));
            row.put("inviterReward", inviterAmt);
            row.put("inviteeReward", inviteeAmt);
            row.put("createdAt", r.getCreatedAt());
            row.put("rewardAt", r.getRewardAt());
            row.put("revokeReason", r.getRevokeReason());
            list.add(row);
        }
        return PageResult.of(page.getTotal(), pn, ps, list);
    }

    /* ------------------------------ 奖励 ------------------------------ */

    public PageResult<Map<String, Object>> rewards(String status, String ruleKey,
                                                   Long pageNum, Long pageSize) {
        long pn = PageResult.normalizePageNum(pageNum);
        long ps = PageResult.normalizePageSize(pageSize);
        var q = Wrappers.<InviteReward>lambdaQuery().orderByDesc(InviteReward::getCreatedAt);
        String st = status == null ? "" : status.trim().toUpperCase(Locale.ROOT);
        if (!st.isEmpty() && !"ALL".equals(st)) {
            q.eq(InviteReward::getStatus, st);
        }
        String rk = ruleKey == null ? "" : ruleKey.trim().toUpperCase(Locale.ROOT);
        if (!rk.isEmpty() && !"ALL".equals(rk)) {
            q.eq(InviteReward::getRuleKey, rk);
        }

        IPage<InviteReward> page = rewardMapper.selectPage(new Page<>(pn, ps), q);
        List<InviteReward> records = page.getRecords();
        if (records.isEmpty()) {
            return PageResult.of(page.getTotal(), pn, ps, Collections.emptyList());
        }

        Map<Long, AppUser> users = userMapper.selectBatchIds(records.stream()
                        .map(InviteReward::getUserId).distinct().collect(Collectors.toList()))
                .stream().collect(Collectors.toMap(AppUser::getId, Function.identity(), (a, b) -> a));
        Map<String, String> ruleNames = ruleMapper.selectList(Wrappers.<InviteRule>lambdaQuery())
                .stream().collect(Collectors.toMap(InviteRule::getRuleKey, InviteRule::getName, (a, b) -> a));

        List<Map<String, Object>> list = new ArrayList<>();
        for (InviteReward r : records) {
            AppUser u = users.get(r.getUserId());
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("id", r.getId());
            row.put("relationId", r.getRelationId());
            row.put("ruleKey", r.getRuleKey());
            row.put("ruleName", ruleNames.getOrDefault(r.getRuleKey(), r.getRuleKey()));
            row.put("userId", r.getUserId());
            row.put("userName", u == null ? "已注销" : u.getNickname());
            row.put("role", r.getRole());
            row.put("amount", r.getAmount());
            row.put("status", r.getStatus());
            row.put("statusLabel", InviteService.statusLabel(r.getStatus()));
            row.put("failReason", r.getFailReason());
            row.put("revokedAmount", r.getRevokedAmount());
            row.put("grantAt", r.getGrantAt());
            row.put("createdAt", r.getCreatedAt());
            list.add(row);
        }
        return PageResult.of(page.getTotal(), pn, ps, list);
    }

    /** 违规回退：关系置 REVOKED，逐笔扣回，返回实际扣回总额。 */
    public Map<String, Object> revoke(long relationId, String reason) {
        String why = reason == null ? "" : reason.trim();
        if (why.isEmpty()) {
            throw new BizException(10001, "请填写回退原因");
        }
        if (why.length() > 128) {
            throw new BizException(10001, "回退原因最多 128 字");
        }
        return txService.revokeRelation(relationId, why);
    }

    /** 单笔失败重试。 */
    public InviteRewardVO retry(long rewardId) {
        InviteReward r = rewardService.retry(rewardId);
        InviteRewardVO vo = new InviteRewardVO();
        vo.setId(r.getId());
        vo.setRelationId(r.getRelationId());
        vo.setRuleKey(r.getRuleKey());
        vo.setUserId(r.getUserId());
        vo.setRole(r.getRole());
        vo.setAmount(r.getAmount());
        vo.setStatus(r.getStatus());
        vo.setStatusLabel(InviteService.statusLabel(r.getStatus()));
        vo.setGrantAt(r.getGrantAt());
        return vo;
    }

    /* ------------------------------ 统计 ------------------------------ */

    public Map<String, Object> stats() {
        List<InviteRelation> rels = relationMapper.selectList(Wrappers.<InviteRelation>lambdaQuery());
        List<InviteReward> rewards = rewardMapper.selectList(Wrappers.<InviteReward>lambdaQuery());

        int rewarded = 0;
        int bound = 0;
        int revoked = 0;
        LocalDate today = LocalDate.now();
        int todayRelations = 0;
        for (InviteRelation r : rels) {
            if ("REWARDED".equals(r.getStatus())) {
                rewarded++;
            } else if ("BOUND".equals(r.getStatus())) {
                bound++;
            } else if ("REVOKED".equals(r.getStatus())) {
                revoked++;
            }
            if (r.getCreatedAt() != null && r.getCreatedAt().toLocalDate().equals(today)) {
                todayRelations++;
            }
        }

        int grantedAmount = 0;
        int revokedAmount = 0;
        int failedCount = 0;
        for (InviteReward r : rewards) {
            if ("GRANTED".equals(r.getStatus())) {
                grantedAmount += r.getAmount() == null ? 0 : r.getAmount();
            } else if ("REVOKED".equals(r.getStatus())) {
                revokedAmount += r.getRevokedAmount() == null ? 0 : r.getRevokedAmount();
            } else if ("FAILED".equals(r.getStatus())) {
                failedCount++;
            }
        }

        Map<String, Object> m = new LinkedHashMap<>();
        m.put("totalRelations", rels.size());
        m.put("rewardedCount", rewarded);
        m.put("boundCount", bound);
        m.put("revokedCount", revoked);
        m.put("todayRelations", todayRelations);
        m.put("grantedAmount", grantedAmount);
        m.put("revokedAmount", revokedAmount);
        m.put("failedCount", failedCount);
        m.put("rewardCount", rewards.size());
        return m;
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

    private int intInRange(Object raw, int min, int max, String label) {
        int v;
        try {
            v = Integer.parseInt(String.valueOf(raw).trim());
        } catch (NumberFormatException e) {
            throw new BizException(10001, label + "必须是整数");
        }
        if (v < min || v > max) {
            throw new BizException(10001, label + "需在 " + min + "~" + max + " 之间");
        }
        return v;
    }

    private String str(Object v) {
        return v == null ? "" : String.valueOf(v).trim();
    }
}
