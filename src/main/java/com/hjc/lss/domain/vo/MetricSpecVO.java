package com.hjc.lss.domain.vo;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

/**
 * 单个测点的「注入规格」，演练台测点级手动注入面板的数据源。
 *
 * <p>为什么需要它：注入面板要在滑块的轨道上标出「滑到哪会触发几级告警」，
 * 而阈值只存在 {@code t_rule.expression} 里（形如 {@code temp > 60}）。
 * 前端不应该自己解析表达式字符串，也不应该把阈值写死在 JS 里
 * （写死就会出现「改了规则但面板刻度没变」的数据不一致）。
 * 因此由后端解析表达式、连同量程与当前值一起下发。</p>
 *
 * @param metricId       测点 ID（注入请求里的键）
 * @param metricCode     测点编码，如 TH-01-temp
 * @param name           测点名，如「温度」
 * @param unit           单位，如 ℃
 * @param devCode        设备编号，如 TH-01
 * @param devType        设备类型：TH / SMOKE / GAS / DOOR
 * @param installPos     安装位置，用于面板上解释「为什么气体探头要贴地」
 * @param rangeMin       量程下限（注入值越界会被判可疑，面板需限制滑块范围）
 * @param rangeMax       量程上限
 * @param step           建议的滑块步长（按量程跨度自动取，0—1 的门磁步长 1）
 * @param switchType     是否开关量（门磁 true）：面板渲染成「关 / 开」两个按钮而不是滑块
 * @param current        当前实时值（内存缓存，可能为 null 表示还没上报）
 * @param quality        质量位：0 正常 / 1 可疑
 * @param ts             当前值的数据时间
 * @param level          该测点当前未关闭告警的最高等级（0 表示无告警）
 * @param thresholds     分级阈值，按数值升序；面板据此画刻度和越限预判
 * @param holdSecondsLeft 该测点「保持注入」剩余秒数（0 表示未保持）
 */
public record MetricSpecVO(
        Long metricId,
        String metricCode,
        String name,
        String unit,
        String devCode,
        String devType,
        String installPos,
        double rangeMin,
        double rangeMax,
        double step,
        boolean switchType,
        BigDecimal current,
        Integer quality,
        LocalDateTime ts,
        int level,
        List<Threshold> thresholds,
        int holdSecondsLeft) {

    /**
     * 一条分级阈值。
     *
     * @param ruleId      规则 ID
     * @param level       告警等级 1 / 2 / 3
     * @param levelLabel  等级名（一级 / 二级 / 三级）
     * @param expression  原始表达式，如 {@code temp > 35 && duration >= 60}
     * @param op          比较符：&gt; &gt;= &lt; &lt;= ==
     * @param value       比较常量（阈值本体）
     * @param durationSec 表达式要求的持续秒数（0 表示立即触发）
     */
    public record Threshold(Long ruleId, int level, String levelLabel, String expression,
                            String op, double value, int durationSec) {
    }
}
