package com.xingguang.delivery.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/** 商品图片来源留痕：每张补图都可反查来源、作者、许可与抓取时间（版权证据链）。 */
@Data
@TableName("dish_image_source")
public class DishImageSourceRecord {

    @TableId(type = IdType.ASSIGN_ID)
    private Long id;
    private Long dishId;
    private String objectKey;
    /** LOCAL_SEED / UNSPLASH / BING_DEMO */
    private String sourceName;
    private String sourceUrl;
    private String sourcePage;
    private String author;
    private String license;
    private LocalDateTime createdAt;
}
