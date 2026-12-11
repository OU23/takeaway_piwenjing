package com.xingguang.delivery.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.xingguang.delivery.common.BizException;
import com.xingguang.delivery.entity.AppUser;
import com.xingguang.delivery.entity.InviteReward;
import com.xingguang.delivery.mapper.AppUserMapper;
import com.xingguang.delivery.mapper.InviteRewardMapper;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;

/**
 * 邀请奖励的单笔发放与扣回（SRS 4.6）。
 *
 * <p>为什么单独一个 Bean：每笔奖励都要用独立事务（REQUIRES_NEW）。
 * 邀请人与被邀请人是两笔钱，一方失败（如被邀请人账号异常）不能把另一方已经到账的钱回滚；
 * 同类内部调用不会触发 Spring 事务代理，所以必须跨 Bean 调用。
 *
 * <p>发放顺序是「先插明细、再加余额」：
 * 明细表的唯一键 (relation_id, rule_key, user_id) 是幂等闸门，
 * 插入成功才加钱；插入冲突说明这笔已经发过，直接返回，绝不重复加余额。
 */
@Service
public class InviteRewardService {

    private final InviteRewardMapper rewardMapper;
    private final AppUserMapper userMapper;

    public InviteRewardService(InviteRewardMapper rewardMapper, AppUserMapper userMapper) {
        this.rewardMapper = rewardMapper;
        this.userMapper = userMapper;
    }

    /**
     * 发放一笔奖励。
     *
     * @return 新写入的明细；已发放过（唯一键冲突）返回 null
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW, rollbackFor = Exception.class)
    public InviteReward grant(long relationId, String ruleKey, long userId, String role, int amount) {
        InviteReward r = new InviteReward();
        r.setRelationId(relationId);
        r.setRuleKey(ruleKey);
        r.setUserId(userId);
        r.setRole(role);
        r.setAmount(amount);
        r.setStatus("PENDING");
        try {
            rewardMapper.insert(r);
        } catch (DuplicateKeyException e) {
            // 幂等：这笔奖励已经处理过（可能并发、可能重试），不再加钱
            return null;
        }

        // 金额为 0 的规则也要留痕，表示该规则已执行，避免反复触发
        if (amount <= 0) {
            r.setStatus("GRANTED");
            r.setGrantAt(LocalDateTime.now());
            rewardMapper.updateById(r);
            return r;
        }

        int rows = userMapper.creditBalance(userId, amount);
        if (rows == 0) {
            // 用户不存在 / 已注销：留 FAILED 供后台重试，不影响另一方发放
            r.setStatus("FAILED");
            r.setFailReason("用户不存在或已注销，奖励未到账");
        } else {
            r.setStatus("GRANTED");
            r.setGrantAt(LocalDateTime.now());
        }
        rewardMapper.updateById(r);
        return r;
    }

    /**
     * 记录一笔「因上限被跳过」的奖励。
     *
     * <p>不写这条记录的话，下次触发会重新判断上限并再次跳过，看起来像无限重试；
     * 写入后唯一键会让同类触发直接短路，状态也更可解释。
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW, rollbackFor = Exception.class)
    public InviteReward skip(long relationId, String ruleKey, long userId, String role, int amount, String reason) {
        InviteReward r = new InviteReward();
        r.setRelationId(relationId);
        r.setRuleKey(ruleKey);
        r.setUserId(userId);
        r.setRole(role);
        r.setAmount(amount);
        r.setStatus("SKIPPED");
        r.setFailReason(reason);
        try {
            rewardMapper.insert(r);
        } catch (DuplicateKeyException e) {
            return null;
        }
        return r;
    }

    /**
     * 发放失败重试（运营后台）。
     *
     * <p>只处理 FAILED：PENDING 说明原事务还没结束，重试会造成重复入账；
     * GRANTED / REVOKED 更不应重试。用 lambdaUpdate 显式 set null 清空失败原因，
     * MyBatis-Plus 默认忽略 null 字段，updateById 清不掉。
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW, rollbackFor = Exception.class)
    public InviteReward retry(long rewardId) {
        InviteReward r = rewardMapper.selectById(rewardId);
        if (r == null) {
            throw new BizException(10001, "奖励记录不存在");
        }
        if (!"FAILED".equals(r.getStatus())) {
            throw new BizException(10001, "只有发放失败的奖励可以重试");
        }
        int amount = r.getAmount() == null ? 0 : r.getAmount();
        int rows = userMapper.creditBalance(r.getUserId(), amount);
        if (rows == 0) {
            rewardMapper.update(null, Wrappers.<InviteReward>lambdaUpdate()
                    .eq(InviteReward::getId, r.getId())
                    .set(InviteReward::getFailReason, "重试失败：用户仍不存在或已注销"));
            throw new BizException(10001, "重试失败：用户不存在或已注销");
        }
        LocalDateTime now = LocalDateTime.now();
        rewardMapper.update(null, Wrappers.<InviteReward>lambdaUpdate()
                .eq(InviteReward::getId, r.getId())
                .set(InviteReward::getStatus, "GRANTED")
                .set(InviteReward::getGrantAt, now)
                .set(InviteReward::getFailReason, null));
        r.setStatus("GRANTED");
        r.setGrantAt(now);
        r.setFailReason(null);
        return r;
    }

    /**
     * 违规回退：按当前余额能扣多少扣多少，记录实际扣回金额。
     *
     * <p>不用「扣成负数」的写法：用户已经把钱花掉时，余额最多扣到 0，
     * 差额留在 revokedAmount 与备注里，便于运营追责或后续补扣，
     * 也避免出现负余额导致下单、退款链路出现异常值。
     *
     * @return 实际扣回金额（分）
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW, rollbackFor = Exception.class)
    public int revoke(long rewardId, String reason) {
        InviteReward r = rewardMapper.selectById(rewardId);
        if (r == null || !"GRANTED".equals(r.getStatus())) {
            return 0;
        }
        AppUser u = userMapper.selectById(r.getUserId());
        int balance = u == null || u.getBalance() == null ? 0 : u.getBalance();
        int tryAmount = Math.min(balance, r.getAmount() == null ? 0 : r.getAmount());
        int deducted = 0;
        if (tryAmount > 0) {
            // debitBalance 自带 balance >= amount 条件，并发下花掉余额会返回 0
            int rows = userMapper.debitBalance(r.getUserId(), tryAmount);
            if (rows > 0) {
                deducted = tryAmount;
            }
        }
        r.setStatus("REVOKED");
        r.setRevokedAmount(deducted);
        r.setRevokeAt(LocalDateTime.now());
        r.setRevokeReason(reason);
        if (deducted < r.getAmount()) {
            r.setFailReason("余额不足，实际扣回 " + deducted + " 分（应扣 " + r.getAmount() + " 分）");
        }
        rewardMapper.updateById(r);
        return deducted;
    }
}
