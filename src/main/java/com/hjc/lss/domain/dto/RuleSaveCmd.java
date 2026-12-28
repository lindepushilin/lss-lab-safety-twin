package com.hjc.lss.domain.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

/**
 * 规则保存请求（FR-M01-004）。
 *
 * @param metricId    所属测点；一条测点可配多条不同等级的规则
 * @param ruleType    THRESHOLD / COMPOSITE
 * @param expression  条件表达式，如 {@code temp > 35 && duration >= 60}
 * @param alarmLevel  告警等级 1—3
 * @param durationSec 持续满足秒数，0 表示立即触发
 * @param silenceSec  去抖抑制窗口秒数，默认 300
 * @param enabled     是否启用
 */
public record RuleSaveCmd(
        @NotNull(message = "请选择测点") Long metricId,
        @NotBlank(message = "请选择规则类型") String ruleType,
        @NotBlank(message = "请填写条件表达式") String expression,
        @NotNull(message = "请选择告警等级") @Min(value = 1, message = "等级为 1—3") @Max(value = 3, message = "等级为 1—3") Integer alarmLevel,
        @Min(value = 0, message = "持续时间不能为负") Integer durationSec,
        @Min(value = 0, message = "抑制窗口不能为负") Integer silenceSec,
        Integer enabled) {
}
