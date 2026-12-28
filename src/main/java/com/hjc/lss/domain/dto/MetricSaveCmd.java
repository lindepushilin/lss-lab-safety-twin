package com.hjc.lss.domain.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;

/**
 * 测点保存请求（FR-M01-003）。
 *
 * @param id         测点 ID，新增时为空
 * @param metricCode 测点编码（设备编号-物理量），全局唯一
 * @param devId      所属设备
 * @param name       测点名称
 * @param unit       单位
 * @param rangeMin   量程下限（用于越量程清洗）
 * @param rangeMax   量程上限
 * @param coordX     平面图 X 坐标（0—1，可为空，后续拖动绑定）
 * @param coordY     平面图 Y 坐标（0—1）
 * @param status     1 启用 / 0 停用
 */
public record MetricSaveCmd(
        Long id,
        @NotBlank(message = "请填写测点编码") String metricCode,
        @NotNull(message = "请选择所属设备") Long devId,
        @NotBlank(message = "请填写测点名称") String name,
        String unit,
        BigDecimal rangeMin,
        BigDecimal rangeMax,
        BigDecimal coordX,
        BigDecimal coordY,
        Integer status) {
}
