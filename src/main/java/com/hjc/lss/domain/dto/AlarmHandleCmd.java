package com.hjc.lss.domain.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

/**
 * 告警处置请求（UC-M03-006、BR-008）。
 *
 * @param alarmId     告警 ID
 * @param handleResult 处置结果：1 误报 / 2 已处理 / 3 需维修
 * @param handleDesc  处置说明，不少于 10 字（服务层二次校验，前端也须即时提示）
 * @param photoUrl    现场照片地址（可选，单张 ≤ 5 MB）
 */
public record AlarmHandleCmd(
        @NotNull(message = "缺少告警编号") Long alarmId,
        @NotNull(message = "请选择处置结果") @Min(value = 1, message = "请选择处置结果") Integer handleResult,
        @NotBlank(message = "请填写处置说明") String handleDesc,
        String photoUrl) {
}
