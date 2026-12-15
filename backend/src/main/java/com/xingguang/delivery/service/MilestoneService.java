package com.xingguang.delivery.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.xingguang.delivery.common.BizException;
import com.xingguang.delivery.entity.AppUser;
import com.xingguang.delivery.entity.InviteMilestone;
import com.xingguang.delivery.entity.InviteMilestoneGrant;
import com.xingguang.delivery.entity.InviteRelation;
import com.xingguang.delivery.mapper.AppUserMapper;
import com.xingguang.delivery.mapper.InviteMilestoneGrantMapper;
import com.xingguang.delivery.mapper.InviteMilestoneMapper;
import com.xingguang.delivery.mapper.InviteRelationMapper;
import com.xingguang.delivery.vo.InviteMilestoneVO;
import com.xingguang.delivery.vo.InviteRankingVO;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 邀请阶梯奖励与排行榜（SRS 4.6 增强）。
 *
 * <p>发奖幂等：先插 {@code invite_milestone_grant}（uk_user_milestone），
 * 插入成功才加余额；重复达标直接跳过，不会重复发钱。
 *
 * <p>回退联动：运营回退邀请关系后重算有效邀请数，已发但不再达标的阶梯奖励会被扣回，
 * 避免「刷够人数拿阶梯奖、再把关系回退」的漏洞。
 */
@Service
public class MilestoneService {

    private static final Logger log = LoggerFactory.getLogger(MilestoneService.class);

    private final InviteMilestoneMapper milestoneMapper;
    private final InviteMilestoneGrantMapper grantMapper;
    private final InviteRelationMapper relationMapper;
    private final AppUserMapper userMapper;

    public MilestoneService(InviteMilestoneMapper milestoneMapper,
                            InviteMilestoneGrantMapper grantMapper,
                            InviteRelationMapper relationMapper,
                            AppUserMapper userMapper) {
        this.milestoneMapper = milestoneMapper;
        this.grantMapper = grantMapper;
        this.relationMapper = relationMapper;
        this.userMapper = userMapper;
    }

    /**
     * 绑定关系入库后调用：检查所有已达标但尚未发放的阶梯。
     *
     * <p>必须用默认的 REQUIRED 加入调用方（bind）事务，才能看到刚插入的关系。
     * 曾用 REQUIRES_NEW，在注册 afterCommit 回调里看不到刚建立的关系，
     * 导致阶梯发奖滞后一次（第 3 人达标不发，第 4 人才发）。
     *
     * <p>单笔发放失败只记日志、不抛异常，避免污染绑定事务。
     */
    @Transactional(rollbackFor = Exception.class)
    public void checkAndGrant(long userId) {
        int count = effectiveCount(userId);
        List<InviteMilestone> list = milestoneMapper.selectList(Wrappers.<InviteMilestone>lambdaQuery()
                .eq(InviteMilestone::getEnabled, 1)
                .le(InviteMilestone::getThreshold, count)
                .orderByAsc(InviteMilestone::getThreshold));
        for (InviteMilestone m : list) {
            int amount = m.getReward() == null ? 0 : m.getReward();
            InviteMilestoneGrant g = new InviteMilestoneGrant();
            g.setUserId(userId);
            g.setMilestoneId(m.getId());
            g.setThreshold(m.getThreshold());
            g.setAmount(amount);
            g.setStatus("GRANTED");
            g.setGrantedAt(LocalDateTime.now());
            try {
                grantMapper.insert(g);
            } catch (DuplicateKeyException e) {
                // 已发过（并发或重复触发），直接跳过，绝不加第二次钱
                continue;
            }
            if (amount <= 0) {
                continue;
            }
            int rows = userMapper.creditBalance(userId, amount);
            if (rows == 0) {
                // 用户不存在/已注销：只记日志，不能抛异常污染绑定事务
                log.warn("[阶梯] 发放失败 userId={} milestone={} 用户不存在或已注销", userId, m.getId());
            }
        }
    }

    /**
     * 违规回退后调用：把不再达标的阶梯奖励扣回。
     *
     * <p>必须用默认的 REQUIRED 加入调用方事务：调用方刚把 relation 改成 REVOKED
     * 但尚未提交，若用 REQUIRES_NEW 新事务看不到这次修改，会误判人数仍达标。
     */
    @Transactional(rollbackFor = Exception.class)
    public void revokeIfBelow(long userId) {
        int count = effectiveCount(userId);
        List<InviteMilestoneGrant> grants = grantMapper.selectList(Wrappers.<InviteMilestoneGrant>lambdaQuery()
                .eq(InviteMilestoneGrant::getUserId, userId)
                .eq(InviteMilestoneGrant::getStatus, "GRANTED"));
        for (InviteMilestoneGrant g : grants) {
            if (g.getThreshold() == null || g.getThreshold() <= count) {
                continue;
            }
            AppUser u = userMapper.selectById(userId);
            int balance = u == null || u.getBalance() == null ? 0 : u.getBalance();
            int actual = Math.min(balance, g.getAmount() == null ? 0 : g.getAmount());
            if (actual > 0) {
                userMapper.debitBalance(userId, actual);
            }
            g.setStatus("REVOKED");
            g.setRevokedAt(LocalDateTime.now());
            g.setRevokeReason("有效邀请人数低于门槛（" + count + "）");
            grantMapper.updateById(g);
        }
    }

    /** 用户端阶梯进度：当前有效邀请数 + 各阶梯达成与到账状态。 */
    public List<InviteMilestoneVO> progress(long userId) {
        int count = effectiveCount(userId);
        List<InviteMilestone> ms = milestoneMapper.selectList(Wrappers.<InviteMilestone>lambdaQuery()
                .eq(InviteMilestone::getEnabled, 1)
                .orderByAsc(InviteMilestone::getThreshold));
        if (ms.isEmpty()) {
            return Collections.emptyList();
        }
        Map<Long, InviteMilestoneGrant> granted = grantMapper.selectList(
                Wrappers.<InviteMilestoneGrant>lambdaQuery().eq(InviteMilestoneGrant::getUserId, userId))
                .stream().collect(Collectors.toMap(InviteMilestoneGrant::getMilestoneId,
                        Function.identity(), (a, b) -> a));

        List<InviteMilestoneVO> out = new ArrayList<>();
        for (InviteMilestone m : ms) {
            InviteMilestoneVO vo = new InviteMilestoneVO();
            vo.setId(m.getId());
            vo.setThreshold(m.getThreshold());
            vo.setName(m.getName());
            vo.setReward(m.getReward());
            vo.setEnabled(m.getEnabled() != null && m.getEnabled() == 1);
            vo.setCurrentCount(count);
            vo.setAchieved(count >= (m.getThreshold() == null ? Integer.MAX_VALUE : m.getThreshold()));
            InviteMilestoneGrant g = granted.get(m.getId());
            vo.setGranted(g != null && "GRANTED".equals(g.getStatus()));
            vo.setGrantedAt(g == null ? null : g.getGrantedAt());
            out.add(vo);
        }
        return out;
    }

    /** 邀请排行榜：按有效邀请数倒序，昵称脱敏，标记当前用户。 */
    public List<InviteRankingVO> ranking(long currentUserId, int limit) {
        int n = Math.max(1, Math.min(100, limit));
        List<Map<String, Object>> rows = relationMapper.ranking(n);
        if (rows.isEmpty()) {
            return Collections.emptyList();
        }

        List<Long> userIds = new ArrayList<>();
        for (Map<String, Object> row : rows) {
            Object v = row.get("inviter_id");
            if (v instanceof Number) {
                userIds.add(((Number) v).longValue());
            }
        }
        Map<Long, AppUser> users = userIds.isEmpty() ? Collections.emptyMap()
                : userMapper.selectBatchIds(userIds).stream()
                        .collect(Collectors.toMap(AppUser::getId, Function.identity(), (a, b) -> a));

        List<InviteRankingVO> out = new ArrayList<>();
        int rank = 1;
        for (Map<String, Object> row : rows) {
            Object v = row.get("inviter_id");
            if (!(v instanceof Number)) {
                continue;
            }
            long uid = ((Number) v).longValue();
            AppUser u = users.get(uid);
            String nickname = u == null ? "已注销用户" : u.getNickname();
            InviteRankingVO vo = new InviteRankingVO();
            vo.setRank(rank++);
            vo.setUserId(uid);
            vo.setNickname(mask(nickname));
            Object c = row.get("invite_count");
            vo.setInviteCount(c instanceof Number ? ((Number) c).intValue() : 0);
            vo.setMe(uid == currentUserId);
            out.add(vo);
        }
        return out;
    }

    /* ------------------------------ 后台配置 ------------------------------ */

    public List<InviteMilestoneVO> adminList() {
        return milestoneMapper.selectList(Wrappers.<InviteMilestone>lambdaQuery()
                .orderByAsc(InviteMilestone::getThreshold)).stream()
                .map(this::toVO).collect(Collectors.toList());
    }

    /** 运营改阶梯门槛/奖励/开关；改后只影响后续达标检查，历史发放不回溯。 */
    public InviteMilestoneVO adminUpdate(long id, Map<String, Object> body) {
        InviteMilestone m = milestoneMapper.selectById(id);
        if (m == null) {
            throw new BizException(10001, "阶梯配置不存在");
        }
        if (body.containsKey("threshold")) {
            m.setThreshold(range(body.get("threshold"), 1, 100000, "邀请人数门槛"));
        }
        if (body.containsKey("reward")) {
            m.setReward(range(body.get("reward"), 0, 100000, "阶梯奖励"));
        }
        if (body.containsKey("name")) {
            String name = body.get("name") == null ? "" : String.valueOf(body.get("name")).trim();
            if (name.isEmpty() || name.length() > 64) {
                throw new BizException(10001, "阶梯名称需为 1-64 字");
            }
            m.setName(name);
        }
        if (body.containsKey("enabled")) {
            m.setEnabled(range(body.get("enabled"), 0, 1, "启用状态"));
        }
        milestoneMapper.updateById(m);
        return toVO(m);
    }

    /* ------------------------------ 工具 ------------------------------ */

    /** 有效邀请人数：已回退关系不计，避免回退后仍占阶梯名额 */
    private int effectiveCount(long userId) {
        Long n = relationMapper.selectCount(Wrappers.<InviteRelation>lambdaQuery()
                .eq(InviteRelation::getInviterId, userId)
                .ne(InviteRelation::getStatus, "REVOKED"));
        return n == null ? 0 : n.intValue();
    }

    private InviteMilestoneVO toVO(InviteMilestone m) {
        InviteMilestoneVO vo = new InviteMilestoneVO();
        vo.setId(m.getId());
        vo.setThreshold(m.getThreshold());
        vo.setName(m.getName());
        vo.setReward(m.getReward());
        vo.setEnabled(m.getEnabled() != null && m.getEnabled() == 1);
        return vo;
    }

    private int range(Object raw, int min, int max, String label) {
        try {
            int v = Integer.parseInt(String.valueOf(raw).trim());
            if (v < min || v > max) {
                throw new BizException(10001, label + "需在 " + min + "~" + max + " 之间");
            }
            return v;
        } catch (NumberFormatException e) {
            throw new BizException(10001, label + "必须是整数");
        }
    }

    private String mask(String nickname) {
        if (nickname == null || nickname.isBlank()) {
            return "星光用户";
        }
        String n = nickname.trim();
        return n.length() <= 1 ? n + "***" : n.charAt(0) + "***";
    }
}
