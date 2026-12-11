package com.xingguang.delivery.vo;

import lombok.Data;

/** 帮助中心 FAQ 展示对象：分类与标签由后端翻译，前端直接渲染。 */
@Data
public class FaqVO {

    private Long id;

    /** 分类 key，前端用于筛选比对 */
    private String category;

    /** 分类中文名，前端直接展示，避免两端各维护一份映射 */
    private String categoryLabel;

    private String question;
    private String answer;

    /** 是否热门 */
    private Boolean hot;
}
