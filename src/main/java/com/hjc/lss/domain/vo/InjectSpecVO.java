package com.hjc.lss.domain.vo;

import java.util.List;

/**
 * 一个实验室的注入规格合集（{@code GET /api/demo/metric-spec} 的出参）。
 *
 * <p>把全局参数（跳变比、断线判定秒数、脉冲周期）一起下发，是为了让面板能算准
 * 「这个值注进去会不会被判可疑」「离断线还有几秒」，
 * 而不是把这些数字在前端再抄一遍——抄一遍就必然有一天和后端不一致。</p>
 *
 * @param labId          实验室 ID
 * @param labName        实验室名
 * @param jumpRatio      跳变可疑阈值（占量程比例），demo 为 0.60
 * @param staleSeconds   断线判定秒数（90 s 无新数据即判数据中断）
 * @param pulseSeconds   自动脉冲周期（10 s），注入值最多维持这么久就被覆盖
 * @param holdMaxSeconds 单次保持注入的最大秒数（防止忘记释放，把演示环境长期锁在越限态）
 * @param metrics        该实验室全部启用测点的规格
 */
public record InjectSpecVO(
        Long labId,
        String labName,
        double jumpRatio,
        int staleSeconds,
        int pulseSeconds,
        int holdMaxSeconds,
        List<MetricSpecVO> metrics) {
}
