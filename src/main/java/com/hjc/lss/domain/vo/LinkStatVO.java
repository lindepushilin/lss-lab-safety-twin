package com.hjc.lss.domain.vo;

import java.time.LocalDateTime;

/**
 * 采集链路自监控统计（FR-M02-005，P2 扩展功能）。
 *
 * @param gwSn            网关序列号
 * @param labName         实验室名称
 * @param online          是否在线
 * @param lastHeartbeat   最后心跳时间
 * @param offlineMinutes  累计离线时长（分钟，取本轮离线时长）
 * @param avgDelaySeconds 平均上报时延（秒）
 * @param invalidPayloads 无效报文数（格式错误/超长）
 * @param expiredPayloads 过期报文数（时间戳超容差，BR-003）
 */
public record LinkStatVO(String gwSn, String labName, boolean online, LocalDateTime lastHeartbeat,
                         long offlineMinutes, double avgDelaySeconds, long invalidPayloads,
                         long expiredPayloads) {
}
