package com.xingguang.delivery.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.xingguang.delivery.entity.IdempotencyRecord;
import com.xingguang.delivery.mapper.IdempotencyRecordMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.LocalDateTime;

/**
 * 幂等键管理：两阶段「占位 → 回填」，解决并发同 key 提交时的竞态。
 *
 * <p>背景（缺陷 N-01）：原先幂等记录写在业务事务的<b>最后一步</b>。
 * 并发请求在上游查询时都查不到记录，于是都往下执行、都建了单，
 * 直到写幂等记录时唯一索引才只放行一个，其余全部抛
 * {@code Duplicate entry ... for key 'idempotency_record.uk_key_scene'}，
 * 前端表现为「系统繁忙」。唯一索引挡住了重复订单，但幂等语义没达成。
 *
 * <p>现在的三段式：
 * <ol>
 *   <li>{@link #reserve} 用<b>独立事务</b>写入占位（result_ref 为空），提交后并发方立刻可见；</li>
 *   <li>业务成功 → {@link #complete} 回填结果引用（订单号），后到的请求据此直接返回同一单；</li>
 *   <li>业务失败 → {@link #release} 删除自己那条空占位，允许用户重试。</li>
 * </ol>
 *
 * <p>为什么必须是独立事务（REQUIRES_NEW）：同事务内写入的占位对并发方不可见，
 * 且 MySQL 可重复读下同一事务的多次普通查询共用首次建立的读视图，
 * 即便对方随后提交也读不到，无法据此返回同一订单。
 */
@Service
public class IdempotencyService {

    private static final Logger log = LoggerFactory.getLogger(IdempotencyService.class);

    /** 占位超过该时长仍无结果，视为进程中断遗留的脏数据，允许后来者回收 */
    private static final Duration STALE_AFTER = Duration.ofSeconds(60);

    private final IdempotencyRecordMapper mapper;

    public IdempotencyService(IdempotencyRecordMapper mapper) {
        this.mapper = mapper;
    }

    /** 占位结果 */
    public enum State {
        /** 抢到了这个 key，接下来由本请求执行真正的业务 */
        ACQUIRED,
        /** 该 key 已有结果，用 {@link Outcome#getResultRef()} 直接返回原结果 */
        HIT,
        /** 该 key 正被其他请求处理中，稍后重试 {@link #reserve} 即可 */
        BUSY
    }

    public static final class Outcome {
        private final State state;
        private final String resultRef;

        private Outcome(State state, String resultRef) {
            this.state = state;
            this.resultRef = resultRef;
        }

        public static Outcome acquired() {
            return new Outcome(State.ACQUIRED, null);
        }

        public static Outcome hit(String resultRef) {
            return new Outcome(State.HIT, resultRef);
        }

        public static Outcome busy() {
            return new Outcome(State.BUSY, null);
        }

        public State getState() {
            return state;
        }

        public String getResultRef() {
            return resultRef;
        }
    }

    /**
     * 尝试占用幂等键：占位用独立事务提交，保证并发方下一轮查询就能看见。
     * 调用方在拿到 {@link State#BUSY} 时应短暂退避后重试。
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW, rollbackFor = Exception.class)
    public Outcome reserve(String idemKey, String scene) {
        IdempotencyRecord exist = find(idemKey, scene);
        if (exist != null) {
            if (exist.getResultRef() != null) {
                return Outcome.hit(exist.getResultRef());
            }
            if (!isStale(exist)) {
                return Outcome.busy();
            }
            // 脏占位（进程中断遗留）：条件删除，避免误删刚刚回填成功的记录
            int removed = mapper.delete(Wrappers.<IdempotencyRecord>lambdaQuery()
                    .eq(IdempotencyRecord::getId, exist.getId())
                    .isNull(IdempotencyRecord::getResultRef));
            if (removed > 0) {
                log.warn("[幂等] 回收超时占位 key={} scene={} 创建于 {}",
                        idemKey, scene, exist.getCreatedAt());
            }
        }

        IdempotencyRecord record = new IdempotencyRecord();
        record.setIdemKey(idemKey);
        record.setScene(scene);
        record.setCreatedAt(LocalDateTime.now());
        try {
            mapper.insert(record);
            return Outcome.acquired();
        } catch (DuplicateKeyException e) {
            // 并发方在我们查询与插入之间抢到了，让它先跑
            return Outcome.busy();
        }
    }

    /** 业务成功后回填结果引用。只回填仍为空的记录，不覆盖已有结果。 */
    @Transactional(propagation = Propagation.REQUIRES_NEW, rollbackFor = Exception.class)
    public void complete(String idemKey, String scene, String resultRef) {
        int n = mapper.update(null, Wrappers.<IdempotencyRecord>lambdaUpdate()
                .set(IdempotencyRecord::getResultRef, resultRef)
                .eq(IdempotencyRecord::getIdemKey, idemKey)
                .eq(IdempotencyRecord::getScene, scene)
                .isNull(IdempotencyRecord::getResultRef));
        if (n == 0) {
            log.warn("[幂等] 回填失败，占位已不存在 key={} scene={} ref={}", idemKey, scene, resultRef);
        }
    }

    /** 业务失败后释放占位，让用户可以直接重试。已回填成功的记录不会被删。 */
    @Transactional(propagation = Propagation.REQUIRES_NEW, rollbackFor = Exception.class)
    public void release(String idemKey, String scene) {
        mapper.delete(Wrappers.<IdempotencyRecord>lambdaQuery()
                .eq(IdempotencyRecord::getIdemKey, idemKey)
                .eq(IdempotencyRecord::getScene, scene)
                .isNull(IdempotencyRecord::getResultRef));
    }

    private IdempotencyRecord find(String idemKey, String scene) {
        return mapper.selectOne(Wrappers.<IdempotencyRecord>lambdaQuery()
                .eq(IdempotencyRecord::getIdemKey, idemKey)
                .eq(IdempotencyRecord::getScene, scene)
                .last("limit 1"));
    }

    private boolean isStale(IdempotencyRecord record) {
        LocalDateTime createdAt = record.getCreatedAt();
        return createdAt == null || createdAt.isBefore(LocalDateTime.now().minus(STALE_AFTER));
    }
}
