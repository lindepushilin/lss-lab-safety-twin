package com.hjc.lss.domain.dto;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;

/**
 * 测点空间绑定请求（FR-M01-003，SRS 5.3 {@code TwinService.bindPoint}）。
 *
 * <p>坐标采用 0—1 归一化值，与平面图像素无关：换分辨率或缩放时无需改数据，
 * 越界坐标（<0 或 >1）直接拒绝，避免点位跑到图外。</p>
 *
 * @param metricId 测点 ID
 * @param coordX   X 坐标（0—1）
 * @param coordY   Y 坐标（0—1）
 */
public record MetricBindCmd(
        @NotNull(message = "缺少测点 ID") Long metricId,
        @NotNull(message = "缺少 X 坐标") @DecimalMin(value = "0.0", message = "坐标范围为 0—1")
        @DecimalMax(value = "1.0", message = "坐标范围为 0—1") BigDecimal coordX,
        @NotNull(message = "缺少 Y 坐标") @DecimalMin(value = "0.0", message = "坐标范围为 0—1")
        @DecimalMax(value = "1.0", message = "坐标范围为 0—1") BigDecimal coordY) {
}
