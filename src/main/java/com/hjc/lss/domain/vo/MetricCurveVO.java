package com.hjc.lss.domain.vo;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

/**
 * 历史曲线数据（FR-M03-001 近 2 小时曲线 / FR-M04-004 历史回放）。
 *
 * @param metricId    测点 ID
 * @param metricCode  测点编码
 * @param name        测点名称
 * @param unit        单位
 * @param granularity 粒度：raw 原始（2 小时）/ 1m 降采样（24 小时，约 1440 点）
 * @param points      曲线点
 */
public record MetricCurveVO(Long metricId, String metricCode, String name, String unit,
                            String granularity, List<Point> points) {

    /**
     * 曲线上的一个点。
     *
     * @param ts    采集时间
     * @param value 数值
     * @param q     质量位，1 时前端画灰点、不连线
     */
    public record Point(LocalDateTime ts, BigDecimal value, int q) {
    }
}
