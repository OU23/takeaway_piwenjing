package com.xingguang.delivery.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.xingguang.delivery.dto.CountRow;
import com.xingguang.delivery.entity.Dish;
import org.apache.ibatis.annotations.Select;

import java.util.List;

public interface DishMapper extends BaseMapper<Dish> {

    /**
     * 按门店分组统计菜品数（N-08）：把「每家门店一次 selectCount」压成一次查询。
     *
     * <p>注意：手写 SQL 不会被全局逻辑删除（{@code logic-delete-field: deleted}）自动加条件，
     * 必须显式写 {@code deleted = 0}，否则会把已软删的菜品算进去，统计口径与原 selectCount 不一致。
     */
    @Select("SELECT shop_id AS id, COUNT(*) AS cnt FROM dish WHERE deleted = 0 GROUP BY shop_id")
    List<CountRow> countGroupByShop();
}
