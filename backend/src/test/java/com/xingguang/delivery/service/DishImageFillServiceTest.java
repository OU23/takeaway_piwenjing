package com.xingguang.delivery.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.xingguang.delivery.config.DeliveryProperties;
import com.xingguang.delivery.entity.DishImageJob;
import com.xingguang.delivery.image.DishImageSource;
import com.xingguang.delivery.image.ImageMatcher;
import com.xingguang.delivery.mapper.DishImageJobMapper;
import com.xingguang.delivery.mapper.DishImageSourceMapper;
import com.xingguang.delivery.mapper.DishMapper;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/**
 * 批量补图任务异常路径单测：循环外异常（DB 不可用）必须落 FAILED，
 * 不能让任务永久停在 RUNNING（前端轮询会永远转圈）。
 */
class DishImageFillServiceTest {

    @Test
    void dbFailureMarksJobFailed() throws Exception {
        DeliveryProperties props = new DeliveryProperties();
        props.getDishImage().setEnabled(true);
        props.getDishImage().setSource("LOCAL_SEED");

        DishMapper dishMapper = mock(DishMapper.class);
        DishImageJobMapper jobMapper = mock(DishImageJobMapper.class);
        DishImageSourceMapper sourceMapper = mock(DishImageSourceMapper.class);
        ObjectStorageService storage = mock(ObjectStorageService.class);
        ImageMatcher matcher = new ImageMatcher();
        DishImageSource mockSource = mock(DishImageSource.class);
        when(mockSource.name()).thenReturn("LOCAL_SEED");
        when(mockSource.available()).thenReturn(true);

        // 关键：查询商品时抛异常，模拟 DB 不可用（循环外异常）
        when(dishMapper.selectList(any())).thenThrow(new RuntimeException("DB down"));

        DishImageFillService svc = new DishImageFillService(
                props, dishMapper, storage, sourceMapper, jobMapper, matcher, List.of(mockSource));

        long jobId = 42L;
        AtomicBoolean canceled = new AtomicBoolean(false);
        // run 为包级可见，测试同包可直接调用；同步执行以捕获落库结果
        svc.run(jobId, false, false, canceled);

        // 验证最后一次状态更新是 FAILED
        ArgumentCaptor<DishImageJob> captor = ArgumentCaptor.forClass(DishImageJob.class);
        verify(jobMapper, atLeastOnce()).updateById(captor.capture());
        List<DishImageJob> updates = captor.getAllValues();
        DishImageJob last = updates.get(updates.size() - 1);
        assertEquals("FAILED", last.getStatus(), "循环外异常必须落 FAILED 而非卡在 RUNNING");
        assertNotNull(last.getFinishedAt());
        assertTrue(last.getErrors() != null && last.getErrors().contains("DB down"),
                "错误明细应包含异常原因");

        // ObjectMapper 能解析 errors 为合法 JSON
        List<?> errs = new ObjectMapper().readValue(last.getErrors(), List.class);
        assertFalse(errs.isEmpty());
    }
}
