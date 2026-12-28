package com.hjc.lss.domain.vo;

import java.util.List;
import java.util.Map;

/**
 * 告警统计（FR-M05-001）。
 *
 * @param total        告警总数
 * @param pending      待确认数
 * @param handling     处置中数
 * @param closed       已关闭数
 * @param byLevel      按等级统计，键为“一级/二级/三级”
 * @param byLab        按实验室统计，含平均处置时长
 * @param avgHandleSec 全局平均处置时长（秒），仅统计已关闭告警
 */
public record AlarmSummaryVO(long total, long pending, long handling, long closed,
                             Map<String, Long> byLevel, List<LabStat> byLab, long avgHandleSec) {

    /**
     * 单个实验室的统计结果。
     *
     * @param labId        实验室 ID
     * @param labName      实验室名称
     * @param count        告警数
     * @param avgHandleSec 平均处置时长（秒）
     */
    public record LabStat(Long labId, String labName, long count, long avgHandleSec) {
    }
}
