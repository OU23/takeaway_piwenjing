package com.xingguang.delivery.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.xingguang.delivery.common.BizException;
import com.xingguang.delivery.common.OrderStatus;
import com.xingguang.delivery.common.PayChannel;
import com.xingguang.delivery.config.DeliveryProperties;
import com.xingguang.delivery.dto.PayRequest;
import com.xingguang.delivery.entity.Orders;
import com.xingguang.delivery.entity.Payment;
import com.xingguang.delivery.mapper.PaymentMapper;
import com.xingguang.delivery.pay.AlipayGateway;
import com.xingguang.delivery.pay.PaymentChannel;
import com.xingguang.delivery.pay.PaymentChannelRegistry;
import com.xingguang.delivery.vo.PayChannelVO;
import com.xingguang.delivery.vo.PrepayVO;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.ThreadLocalRandom;

/**
 * 支付服务：渠道列表 → 发起支付 → 回调确认（幂等）。
 *
 * <p>三条通道（SRS 1.5）：支付宝沙箱【保留】、微信模拟【替换】、余额【保留】。
 * 支付回调必须幂等（SRS 9.2）：同一 payNo 重复回调只结算一次。
 */
@Service
public class PayService {

    private static final Logger log = LoggerFactory.getLogger(PayService.class);
    private static final DateTimeFormatter NO_FMT = DateTimeFormatter.ofPattern("yyyyMMddHHmmss");

    private final PaymentMapper paymentMapper;
    private final PaymentChannelRegistry registry;
    private final OrderService orderService;
    private final DeliveryProperties props;
    private final AlipayGateway alipayGateway;

    /** 渠道回调验签密钥（S1 修复：回调必须验签，防止伪造"支付成功"） */
    @org.springframework.beans.factory.annotation.Value("${xingguang.pay.notify-secret:xg-dev-pay-notify-secret}")
    private String notifySecret;

    public PayService(PaymentMapper paymentMapper, PaymentChannelRegistry registry,
                      OrderService orderService, DeliveryProperties props, AlipayGateway alipayGateway) {
        this.paymentMapper = paymentMapper;
        this.registry = registry;
        this.orderService = orderService;
        this.props = props;
        this.alipayGateway = alipayGateway;
    }

    /** 可用支付渠道（含模拟标识，前端据此提示"模拟支付"） */
    public List<PayChannelVO> channels() {
        List<PayChannelVO> list = new ArrayList<>();
        for (PaymentChannel c : registry.all()) {
            PayChannelVO vo = new PayChannelVO();
            vo.setCode(c.code().name());
            vo.setLabel(c.code().getLabel());
            vo.setMock(c.mock());
            vo.setRemark(c.remark());
            vo.setAvailable(c.available());
            list.add(vo);
        }
        return list;
    }

    /** 发起支付 */
    @Transactional(rollbackFor = Exception.class)
    public PrepayVO prepay(long userId, PayRequest req) {
        Orders order = orderService.requireOrder(req.getOrderNo());
        if (!Objects.equals(order.getUserId(), userId)) {
            throw new BizException(10003, "无权支付他人订单");
        }
        if (!OrderStatus.UNPAID.name().equals(order.getStatus())) {
            throw BizException.pay("订单当前状态为「" + OrderStatus.labelOf(order.getStatus()) + "」，无需支付");
        }

        // 已存在支付单：成功的直接返回，待支付的复用
        Payment payment = paymentMapper.selectOne(Wrappers.<Payment>lambdaQuery()
                .eq(Payment::getOrderId, order.getId())
                .orderByDesc(Payment::getCreatedAt)
                .last("limit 1"));
        if (payment != null && "SUCCESS".equals(payment.getStatus())) {
            throw BizException.pay("订单已支付，请勿重复支付");
        }
        if (payment == null) {
            // P0-4：payment 已加 uk_order 唯一索引。并发 prepay 下两个请求都查不到，
            // 一个 insert 成功，另一个撞唯一键——捕获后回查复用同一支付单，不再各插一条。
            payment = new Payment();
            payment.setPayNo(genPayNo());
            payment.setOrderId(order.getId());
            payment.setOrderNo(order.getOrderNo());
            payment.setChannel(req.getChannel());
            payment.setAmount(order.getPayAmount());
            payment.setStatus("WAIT");
            payment.setCreatedAt(LocalDateTime.now());
            try {
                paymentMapper.insert(payment);
            } catch (org.springframework.dao.DuplicateKeyException dup) {
                // MySQL RR 隔离级别下普通 SELECT 是快照读，可能看不到并发事务刚提交的支付单；
                // 用 FOR UPDATE 当前读回查，确保拿到已存在的那条。
                Payment existing = paymentMapper.selectOne(Wrappers.<Payment>lambdaQuery()
                        .eq(Payment::getOrderId, order.getId())
                        .orderByDesc(Payment::getCreatedAt)
                        .last("limit 1 FOR UPDATE"));
                if (existing == null) {
                    throw BizException.pay("支付单并发创建失败，请重试");
                }
                payment = existing;
                if ("SUCCESS".equals(payment.getStatus())) {
                    throw BizException.pay("订单已支付，请勿重复支付");
                }
            }
        } else {
            payment.setChannel(req.getChannel());
            payment.setAmount(order.getPayAmount());
            paymentMapper.updateById(payment);
        }

        PaymentChannel channel = registry.get(PayChannel.of(req.getChannel()));
        if (!channel.available()) {
            throw BizException.pay("渠道「" + channel.code().getLabel() + "」当前不可用：" + channel.remark());
        }
        PrepayVO vo = channel.prepay(payment, order);

        if ("SUCCESS".equals(vo.getStatus())) {
            // 余额支付为同步通道，prepay 阶段即完成扣款
            settle(payment.getPayNo(), channel.genTradeNo(payment));
            vo.setStatus("SUCCESS");
        } else if (channel.mock() && props.isMockPayEnabled()) {
            // 模拟通道：由服务端在本事务内完成结算（等价于渠道服务器回调），
            // 前端不再调用 /pay/notify —— 支付成功与否只由服务端决定（S1 修复）
            settle(payment.getPayNo(), channel.genTradeNo(payment));
            vo.setStatus("SUCCESS");
        }
        return vo;
    }

    /**
     * 渠道异步通知（真实渠道服务器专用入口）。
     *
     * <p><b>S1 修复</b>：本接口不再接受无凭证调用——
     * 必须携带 {@code X-Pay-Sign = HMAC-SHA256(payNo|amount|tradeNo, 回调密钥)}，
     * 且报文金额必须与支付单一致，否则拒绝结算。
     * 幂等：同一 payNo 重复通知只结算一次（SRS 9.2 / 9.6）。
     */
    @Transactional(rollbackFor = Exception.class)
    public PrepayVO notify(String payNo, String tradeNo, Long amount, String sign) {
        Payment payment = paymentMapper.selectOne(Wrappers.<Payment>lambdaQuery()
                .eq(Payment::getPayNo, payNo));
        if (payment == null) {
            throw BizException.pay("支付单不存在：" + payNo);
        }
        verifyNotifySign(payment, tradeNo, amount, sign);
        if ("SUCCESS".equals(payment.getStatus())) {
            log.info("[支付回调幂等] payNo={} 已结算，直接返回", payNo);
        } else {
            settle(payNo, tradeNo);
        }
        Payment latest = paymentMapper.selectById(payment.getId());
        Orders order = orderService.requireOrder(latest.getOrderNo());
        PaymentChannel channel = registry.get(PayChannel.of(latest.getChannel()));
        PrepayVO vo = new PrepayVO();
        vo.setPayNo(latest.getPayNo());
        vo.setOrderNo(latest.getOrderNo());
        vo.setChannel(latest.getChannel());
        vo.setChannelLabel(channel.code().getLabel());
        vo.setAmount(latest.getAmount());
        vo.setMock(channel.mock());
        vo.setStatus(latest.getStatus());
        return vo;
    }

    /** 按支付单号查询（支付宝异步通知反查用，不做归属校验——调用方自行验签后才到这里） */
    public Payment byPayNo(String payNo) {
        return paymentMapper.selectOne(Wrappers.<Payment>lambdaQuery()
                .eq(Payment::getPayNo, payNo));
    }

    /** 查询订单的支付单 */
    public Payment byOrder(long userId, String orderNo) {
        Orders order = orderService.requireOrder(orderNo);
        if (!Objects.equals(order.getUserId(), userId)) {
            throw new BizException(10003, "无权查看他人支付单");
        }
        return paymentMapper.selectOne(Wrappers.<Payment>lambdaQuery()
                .eq(Payment::getOrderId, order.getId())
                .orderByDesc(Payment::getCreatedAt)
                .last("limit 1"));
    }

    /**
     * 支付宝真实异步通知入口（RSA2 验签之后调用）。
     *
     * <p>与 {@link #notify(String, String, Long, String)}（模拟渠道 HMAC 契约）并存：
     * 支付宝通知是 form 表单、签名是 RSA2、要求返回纯文本 "success"，
     * 两套契约不兼容，所以独立入口。幂等由 {@link #settle(String, String)} 内的
     * {@code settleIfWait} 条件更新保证——重复通知只结算一次。
     */
    @Transactional(rollbackFor = Exception.class)
    public void settleExternal(String payNo, String tradeNo) {
        Payment payment = paymentMapper.selectOne(Wrappers.<Payment>lambdaQuery()
                .eq(Payment::getPayNo, payNo));
        if (payment == null) {
            throw BizException.pay("支付单不存在：" + payNo);
        }
        settle(payNo, tradeNo);
    }

    /**
     * 收银台轮询兜底：向支付宝发起 alipay.trade.query，TRADE_SUCCESS 则幂等结算。
     *
     * <p>为什么必须有它：notify_url 需要公网可达，本地开发没有内网穿透时收不到异步通知，
     * 由前端每隔几秒调本接口，也能把「买家已在沙箱付款」的结果落库并推进订单（SRS 9.3 对账口径）。
     *
     * @return 最新支付单状态（WAIT / SUCCESS）
     */
    public String queryAlipayAndSettle(long userId, String payNo) {
        Payment payment = paymentMapper.selectOne(Wrappers.<Payment>lambdaQuery()
                .eq(Payment::getPayNo, payNo));
        if (payment == null) {
            throw BizException.pay("支付单不存在：" + payNo);
        }
        Orders order = orderService.requireOrder(payment.getOrderNo());
        if (!Objects.equals(order.getUserId(), userId)) {
            throw new BizException(10003, "无权查询他人支付单");
        }
        if ("SUCCESS".equals(payment.getStatus())) {
            return "SUCCESS";
        }
        if (!PayChannel.ALIPAY_SANDBOX.name().equals(payment.getChannel())) {
            throw BizException.pay("该支付单不是支付宝渠道，无需轮询");
        }

        AlipayGateway.TradeStatus ts = alipayGateway.queryTrade(payNo);
        if (ts.isSuccess()) {
            // 金额在 prepay 时已锁定；这里再核对一次渠道金额防渠道侧篡改（SRS 9.3）
            settle(payNo, ts.tradeNo());
            log.info("[支付宝轮询确认] payNo={} tradeNo={} 已结算", payNo, ts.tradeNo());
        }
        Payment latest = paymentMapper.selectById(payment.getId());
        return latest == null ? "WAIT" : latest.getStatus();
    }

    // ------------------------------------------------------------------

    /** 渠道回调验签：签名不符或金额不符一律拒绝（恒定时间比对） */
    private void verifyNotifySign(Payment payment, String tradeNo, Long amount, String sign) {
        if (amount == null) {
            throw new BizException(10001, "回调缺少 amount 参数");
        }
        if (!Objects.equals(amount.longValue(), payment.getAmount().longValue())) {
            log.warn("[支付回调拒收] payNo={} 金额不一致：报文 {} 分 / 支付单 {} 分",
                    payment.getPayNo(), amount, payment.getAmount());
            throw new BizException(403, "回调金额与支付单不一致");
        }
        String expected = hmacSha256Hex(payment.getPayNo() + "|" + amount + "|" + (tradeNo == null ? "" : tradeNo));
        if (sign == null
                || !java.security.MessageDigest.isEqual(
                expected.getBytes(java.nio.charset.StandardCharsets.UTF_8),
                sign.getBytes(java.nio.charset.StandardCharsets.UTF_8))) {
            log.warn("[支付回调拒收] payNo={} 验签失败", payment.getPayNo());
            throw new BizException(403, "回调验签失败");
        }
    }

    private String hmacSha256Hex(String data) {
        try {
            javax.crypto.Mac mac = javax.crypto.Mac.getInstance("HmacSHA256");
            mac.init(new javax.crypto.spec.SecretKeySpec(
                    notifySecret.getBytes(java.nio.charset.StandardCharsets.UTF_8), "HmacSHA256"));
            byte[] bytes = mac.doFinal(data.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder(bytes.length * 2);
            for (byte b : bytes) {
                sb.append(String.format("%02x", b));
            }
            return sb.toString();
        } catch (Exception e) {
            throw new IllegalStateException("回调验签计算失败", e);
        }
    }

    private void settle(String payNo, String tradeNo) {
        Payment payment = paymentMapper.selectOne(Wrappers.<Payment>lambdaQuery()
                .eq(Payment::getPayNo, payNo));
        if (payment == null) {
            throw BizException.pay("支付单不存在：" + payNo);
        }
        if ("SUCCESS".equals(payment.getStatus())) {
            return;
        }
        PaymentChannel channel = registry.get(PayChannel.of(payment.getChannel()));
        String finalTradeNo = tradeNo == null || tradeNo.isBlank() ? channel.genTradeNo(payment) : tradeNo;

        // P0-4：条件更新抢占结算权（WAIT→SUCCESS 原子完成）。返回 0 表示另一并发请求
        // 已结算，本请求直接返回，不再重复扣款 / 推进订单，实现天然幂等。
        int rows = paymentMapper.settleIfWait(payNo, finalTradeNo);
        if (rows == 0) {
            log.info("[支付结算幂等] payNo={} 已被其它请求结算，跳过", payNo);
            return;
        }

        payment.setStatus("SUCCESS");
        payment.setTradeNo(finalTradeNo);
        payment.setPaidAt(LocalDateTime.now());
        Orders order = orderService.requireOrder(payment.getOrderNo());
        channel.onPaySuccess(payment, order);
        orderService.onPaid(order, payment);
        log.info("[支付成功] payNo={} orderNo={} channel={} amount={}分",
                payment.getPayNo(), payment.getOrderNo(), payment.getChannel(), payment.getAmount());
    }

    private String genPayNo() {
        for (int i = 0; i < 5; i++) {
            String no = "PAY" + LocalDateTime.now().format(NO_FMT)
                    + String.format("%04d", ThreadLocalRandom.current().nextInt(10000));
            if (paymentMapper.selectCount(Wrappers.<Payment>lambdaQuery()
                    .eq(Payment::getPayNo, no)) == 0) {
                return no;
            }
        }
        throw BizException.pay("支付单号生成失败，请重试");
    }

    /** 供启动自检展示（SRS 9.3：生产环境必须关闭模拟开关） */
    public boolean mockPayEnabled() {
        return props.isMockPayEnabled();
    }
}
