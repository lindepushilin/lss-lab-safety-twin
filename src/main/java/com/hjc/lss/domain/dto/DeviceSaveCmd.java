package com.hjc.lss.domain.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.time.LocalDate;

/**
 * 设备台账保存请求（FR-M01-002）。
 *
 * <p>实验室归属不从前端传：由所选网关反查 {@code t_gateway.lab_id} 后回填，
 * 防止前端传入错误实验室导致数据权限错乱。</p>
 *
 * @param id         设备 ID，新增时为空
 * @param devCode    设备编号，网关内唯一
 * @param gwId       所属网关
 * @param devType    设备类型：TH / SMOKE / GAS / DOOR
 * @param model      型号
 * @param installPos 安装位置
 * @param calibDate  最近校准日期
 * @param status     1 启用 / 0 停用（停用需二次确认，由前端保证）
 */
public record DeviceSaveCmd(
        Long id,
        @NotBlank(message = "请填写设备编号") String devCode,
        @NotNull(message = "请选择所属网关") Long gwId,
        @NotBlank(message = "请选择设备类型") String devType,
        String model,
        String installPos,
        LocalDate calibDate,
        Integer status) {
}
