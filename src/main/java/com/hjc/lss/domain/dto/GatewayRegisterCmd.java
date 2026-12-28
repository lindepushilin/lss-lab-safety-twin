package com.hjc.lss.domain.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

/**
 * 网关接入注册请求（UC-M01-001，BR-002）。
 *
 * <p>签名计算：{@code HMAC-SHA256(gwSn + ts + nonce, 预置密钥)}，
 * 平台侧用同样算法重算；时间戳偏差超过 300 s 视为重放并拒绝。</p>
 *
 * @param gwSn  网关序列号
 * @param ts    网关本地时间戳（秒）
 * @param nonce 随机数，单次有效
 * @param sign  HMAC-SHA256 签名（十六进制小写）
 */
public record GatewayRegisterCmd(
        @NotBlank(message = "缺少网关序列号") String gwSn,
        @NotNull(message = "缺少时间戳") Long ts,
        @NotBlank(message = "缺少随机数") String nonce,
        @NotBlank(message = "缺少签名") String sign) {
}
