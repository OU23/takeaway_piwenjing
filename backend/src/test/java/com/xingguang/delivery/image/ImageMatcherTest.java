package com.xingguang.delivery.image;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** 图片匹配策略单测：菜名清洗、中英映射、候选打分阈值。 */
class ImageMatcherTest {

    private final ImageMatcher matcher = new ImageMatcher();

    @Test
    void cleanRemovesNoiseAndSpecs() {
        assertEquals("红烧牛肉面", matcher.clean("招牌红烧牛肉面"));
        assertEquals("奶茶", matcher.clean("（热销）珍珠奶茶".replace("珍珠", "")));
        assertEquals("鲜花朵", matcher.clean("鲜花11朵"));
    }

    @Test
    void keywordUsesEnglishMap() {
        assertEquals("beef noodle soup", matcher.keyword("招牌红烧牛肉面", null));
        assertEquals("milk tea", matcher.keyword("芋泥波波奶茶", null));
        assertEquals("croissant", matcher.keyword("海盐黄油可颂", null));
    }

    @Test
    void scoreRewardsTitleAndLicense() {
        var good = new DishImageSource.ImageCandidate("u1", "beef noodle soup", "photographer",
                "UNSPLASH", "page", 1200, 800);
        var bad = new DishImageSource.ImageCandidate("u2", "random photo", "", "", "", 200, 100);
        double s1 = matcher.score("beef noodle soup", good, 400);
        double s2 = matcher.score("beef noodle soup", bad, 400);
        assertTrue(s1 > s2, "相关且有许可的候选应显著高于无关候选");
        assertTrue(s1 >= 0.45, "相关候选应过阈值");
        assertTrue(s2 < 0.45, "无关候选应低于阈值");
    }

    @Test
    void similarityHandlesContainment() {
        var exact = new DishImageSource.ImageCandidate("u", "milk tea", "a", "L", "p", 800, 600);
        assertEquals(1.0, matcher.score("milk tea", exact, 400), 0.15);
    }
}
