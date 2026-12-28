package com.hjc.lss.domain.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

/**
 * 网关台账保存请求（FR-M01-001 前置条件：管理员先登记网关序列号与所在实验室）。
 *
 * @param gwSn      网关序列号，全局唯一（BR-001）
 * @param labId     所属实验室
 * @param secret    预置密钥明文，仅此处一次性传入，服务端用 AES-256 加密后落库，永不回传
 * @param fwVersion 固件版本
 * @param status    1 启用 / 0 停用
 */
public record GatewaySaveCmd(
        @NotBlank(message = "请填写网关序列号") String gwSn,
        @NotNull(message = "请选择所属实验室") Long labId,
        @NotBlank(message = "请填写预置密钥") String secret,
        String fwVersion,
        Integer status) {
}
