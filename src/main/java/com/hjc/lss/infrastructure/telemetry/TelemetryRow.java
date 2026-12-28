package com.hjc.lss.infrastructure.telemetry;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 一条待写入时序库的遥测记录。
 *
 * <p>字段与 TDengine 超级表 {@code st_telemetry} 一一对应：
 * {@code ts / val / q} 为数据列，{@code metric_id / lab_id} 为标签列。</p>
 *
 * @param metricId 测点 ID（标签，决定写入哪张子表）
 * @param labId    实验室 ID（标签，供按实验室聚合查询）
 * @param ts       采集时间，同一测点同一秒重复写入会覆盖（BR-009 限频合并的实现基础）
 * @param val      数值
 * @param q        质量位：0 正常 / 1 可疑
 */
public record TelemetryRow(Long metricId, Long labId, LocalDateTime ts, BigDecimal val, int q) {
}
