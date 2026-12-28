package com.hjc.lss.domain.vo;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 实时看板的测点卡片数据（FR-M03-001）。
 *
 * <p>{@code level} 取值 0—3：0 表示正常，1/2/3 表示当前存在对应等级的未关闭告警，
 * 前端据此取 {@code AlarmLevel} 的颜色给状态灯上色（BR-011）。</p>
 *
 * @param metricId   测点 ID
 * @param metricCode 测点编码
 * @param devCode    设备编号
 * @param name       测点名称
 * @param unit       单位
 * @param value      最新值；离线时仍展示最后已知值（BR-010）
 * @param quality    质量位：0 正常 / 1 可疑（灰点）
 * @param ts         数据时间；与当前时间差超过 90 s 时前端显示“数据暂停”
 * @param level      当前告警等级，0 为正常
 * @param coordX     平面坐标，供大屏定位
 * @param coordY     平面坐标
 */
public record MetricLatestVO(Long metricId, String metricCode, String devCode, String name, String unit,
                             BigDecimal value, Integer quality, LocalDateTime ts, int level,
                             BigDecimal coordX, BigDecimal coordY) {
}
