package com.hjc.lss.domain.vo;

import java.time.LocalDateTime;

/**
 * 网关接入结果（SRS 5.3 {@code registerGateway} 出参）。
 *
 * @param token       接入令牌，24 h 有效（SRS 4.2（1））
 * @param expireAt    令牌到期时间
 * @param brokerUrl   MQTT 接入地址（TLS 8883）
 * @param topicPrefix 该网关的 Topic 前缀 {@code /lss/gw/{gwSn}}
 */
public record GatewayRegisterVO(String token, LocalDateTime expireAt, String brokerUrl, String topicPrefix) {
}
