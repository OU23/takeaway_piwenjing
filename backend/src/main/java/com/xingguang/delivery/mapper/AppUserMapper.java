package com.xingguang.delivery.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.xingguang.delivery.entity.AppUser;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Update;

public interface AppUserMapper extends BaseMapper<AppUser> {

    /**
     * P0-4：余额原子扣减。仅在余额充足时扣款，返回受影响行数。
     *
     * <p>{@code balance >= amount} 条件与扣减在同一条 SQL 内完成，避免「读-改-写」
     * 在并发下后写覆盖前写（扣一次钱拿两笔订单 / 余额被压成负数）。
     *
     * @return 1 表示扣款成功；0 表示余额不足或用户不存在
     */
    @Update("UPDATE app_user SET balance = balance - #{amount} " +
            "WHERE id = #{userId} AND deleted = 0 AND balance >= #{amount}")
    int debitBalance(@Param("userId") Long userId, @Param("amount") int amount);

    /**
     * P0-4：余额原子退回。返回受影响行数。
     */
    @Update("UPDATE app_user SET balance = balance + #{amount} " +
            "WHERE id = #{userId} AND deleted = 0")
    int creditBalance(@Param("userId") Long userId, @Param("amount") int amount);
}
