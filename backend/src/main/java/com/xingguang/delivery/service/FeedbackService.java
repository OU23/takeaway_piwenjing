package com.xingguang.delivery.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.xingguang.delivery.common.BizException;
import com.xingguang.delivery.entity.AppUser;
import com.xingguang.delivery.entity.Complaint;
import com.xingguang.delivery.entity.Orders;
import com.xingguang.delivery.mapper.AppUserMapper;
import com.xingguang.delivery.mapper.ComplaintMapper;
import com.xingguang.delivery.mapper.OrdersMapper;
import com.xingguang.delivery.vo.FeedbackVO;
import org.springframework.stereotype.Service;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * 意见反馈（SRS 4.10）：用户提交后写入既有 complaint 表，
 * 运营后台「客诉管理」直接可见，不需要再维护第二套工单模型。
 *
 * <p>订单号可选：配送超时、餐品质量等问题通常有订单；账号、优惠类问题可以不带。
 * 一旦填写，必须属于当前用户——否则用户可以拿别人的订单号伪造工单，
 * 后台按订单号回查时会串到他人订单上。
 */
@Service
public class FeedbackService {

    /** 反馈类型：与 complaint.type 注释保持一致 */
    private static final Map<String, String> TYPE_LABELS = new LinkedHashMap<>();

    static {
        TYPE_LABELS.put("REFUND", "退款问题");
        TYPE_LABELS.put("DELAY", "配送超时");
        TYPE_LABELS.put("QUALITY", "餐品质量");
        TYPE_LABELS.put("SERVICE", "服务态度");
        TYPE_LABELS.put("OTHER", "其他问题");
    }

    private static final Map<String, String> STATUS_LABELS = new LinkedHashMap<>();

    static {
        STATUS_LABELS.put("OPEN", "待处理");
        STATUS_LABELS.put("HANDLING", "处理中");
        STATUS_LABELS.put("RESOLVED", "已解决");
        STATUS_LABELS.put("CLOSED", "已关闭");
    }

    private final ComplaintMapper complaintMapper;
    private final AppUserMapper appUserMapper;
    private final OrdersMapper ordersMapper;

    public FeedbackService(ComplaintMapper complaintMapper, AppUserMapper appUserMapper,
                           OrdersMapper ordersMapper) {
        this.complaintMapper = complaintMapper;
        this.appUserMapper = appUserMapper;
        this.ordersMapper = ordersMapper;
    }

    /** 提交反馈，返回刚写入的工单（前端据此立即插入「我的反馈」列表）。 */
    public FeedbackVO submit(long userId, Map<String, Object> body) {
        String type = normalizeType(body.get("type"));
        String content = str(body.get("content"));
        if (content.length() < 5) {
            throw new BizException(10001, "请至少填写 5 个字，方便客服定位问题");
        }
        if (content.length() > 200) {
            throw new BizException(10001, "反馈内容最多 200 字");
        }

        String orderNo = str(body.get("orderNo"));
        if (!orderNo.isEmpty()) {
            if (orderNo.length() > 32) {
                throw new BizException(10001, "订单号格式不正确");
            }
            Long owned = ordersMapper.selectCount(Wrappers.<Orders>lambdaQuery()
                    .eq(Orders::getOrderNo, orderNo)
                    .eq(Orders::getUserId, userId));
            if (owned == null || owned == 0) {
                throw new BizException(10001, "关联订单不存在或不属于当前账号");
            }
        }

        String level = "URGENT".equalsIgnoreCase(str(body.get("level"))) ? "URGENT" : "NORMAL";

        Complaint row = new Complaint();
        row.setOrderNo(orderNo.isEmpty() ? null : orderNo);
        row.setUserId(userId);
        row.setUserName(nicknameOf(userId));
        row.setType(type);
        row.setLevel(level);
        row.setContent(content);
        row.setStatus("OPEN");
        row.setDeleted(0);
        complaintMapper.insert(row);
        return toVO(row);
    }

    /** 我的反馈：按提交时间倒序，最多 20 条（用户侧只关心最近的问题）。 */
    public List<FeedbackVO> listMine(long userId) {
        return complaintMapper.selectList(Wrappers.<Complaint>lambdaQuery()
                        .eq(Complaint::getUserId, userId)
                        .eq(Complaint::getDeleted, 0)
                        .orderByDesc(Complaint::getCreatedAt)
                        .last("LIMIT 20"))
                .stream().map(this::toVO).collect(Collectors.toList());
    }

    private String normalizeType(Object raw) {
        String t = str(raw).toUpperCase(Locale.ROOT);
        if (!TYPE_LABELS.containsKey(t)) {
            throw new BizException(10001, "反馈类型不合法");
        }
        return t;
    }

    private String nicknameOf(long userId) {
        AppUser u = appUserMapper.selectById(userId);
        if (u == null || u.getNickname() == null || u.getNickname().isBlank()) {
            return "星光用户";
        }
        return u.getNickname();
    }

    private FeedbackVO toVO(Complaint c) {
        FeedbackVO vo = new FeedbackVO();
        vo.setId(c.getId());
        vo.setOrderNo(c.getOrderNo());
        vo.setType(c.getType());
        vo.setTypeLabel(TYPE_LABELS.getOrDefault(c.getType(), "其他问题"));
        vo.setLevel(c.getLevel());
        vo.setLevelLabel("URGENT".equalsIgnoreCase(c.getLevel()) ? "紧急" : "普通");
        vo.setContent(c.getContent());
        vo.setStatus(c.getStatus());
        vo.setStatusLabel(STATUS_LABELS.getOrDefault(c.getStatus(), c.getStatus()));
        vo.setHandleNote(c.getHandleNote());
        vo.setCreatedAt(c.getCreatedAt());
        return vo;
    }

    private String str(Object v) {
        return v == null ? "" : String.valueOf(v).trim();
    }
}
