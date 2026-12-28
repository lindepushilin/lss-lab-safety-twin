package com.hjc.lss.domain.vo;

import java.util.List;

/**
 * 实验室风险画像（看板“实验室风险概览”一行一条）。
 *
 * <p>与 {@code t_lab.risk_level} 的区别：{@code staticLevel} 是实验室建账时登记的
 * <b>固有风险</b>（工艺、面积、危化品存量），一年也不改一次；{@code score} 是
 * 每次请求用<b>实时数据</b>重算的<b>动态风险分</b>——同一间实验室今天和上周的分数
 * 会因为告警、可疑值、数据中断而变化。看板同时展示两者，答辩时可以直接讲
 * “固有风险 3 级的 A301，当前动态评分 78，因为有一条一级烟雾告警未处置”。</p>
 *
 * @param labId        实验室 ID
 * @param labCode      实验室编号，如 LAB-A301
 * @param labName      实验室名称
 * @param staticLevel  固有风险等级：1 低 / 2 中 / 3 高
 * @param score        动态风险评分 0—100
 * @param grade        风险判定：极高 / 高 / 中 / 低
 * @param gradeColor   判定对应的展示色（与告警等级色同源，前端直接用）
 * @param metricCount  在册测点数
 * @param alarmOpen    未关闭告警数（待确认 + 处置中）
 * @param alarmL1      未关闭的一级告警数
 * @param alarmL2      未关闭的二级告警数
 * @param alarmL3      未关闭的三级告警数
 * @param suspectCount 质量位 = 1（可疑）的测点数
 * @param staleCount   无数据 / 数据中断（超过 90 s 未更新）的测点数
 * @param topReason    主要风险来源（一句话，取贡献最大项）
 * @param reasons      全部风险因子说明，按贡献从大到小
 */
public record LabRiskVO(Long labId, String labCode, String labName, int staticLevel,
                        int score, String grade, String gradeColor,
                        int metricCount, int alarmOpen, int alarmL1, int alarmL2, int alarmL3,
                        int suspectCount, int staleCount,
                        String topReason, List<String> reasons) {
}
