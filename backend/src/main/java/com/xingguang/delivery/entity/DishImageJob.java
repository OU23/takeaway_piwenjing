package com.xingguang.delivery.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/** 商品图片批量补全任务的进度记录。 */
@Data
@TableName("dish_image_job")
public class DishImageJob {

    @TableId(type = IdType.ASSIGN_ID)
    private Long id;
    private String source;
    private String status;
    private Integer total;
    private Integer done;
    private Integer success;
    private Integer failed;
    private Integer skipped;
    private Integer dryRun;
    private String errors;
    private LocalDateTime createdAt;
    private LocalDateTime finishedAt;
}
