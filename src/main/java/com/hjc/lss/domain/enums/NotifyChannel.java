package com.hjc.lss.domain.enums;

/**
 * 通知渠道（SRS 表 5-3、BR-004）。
 *
 * <p>一级告警 {@code WECOM + SMS + SCREEN}；二级 {@code WECOM + SCREEN}；三级仅 {@code IN_APP}。
 * 渠道失败时的降级顺序由 {@code NotifyServiceImpl} 负责，本枚举只表达“渠道是谁”。</p>
 */
public enum NotifyChannel {

    /** 企业微信机器人 Webhook */
    WECOM("企业微信"),
    /** 短信网关，仅一级告警使用，单号码每日 ≤ 10 条 */
    SMS("短信"),
    /** 数字孪生大屏声光提醒（WebSocket 推送 + 前端播放提示音） */
    SCREEN("大屏"),
    /** 站内消息，兜底渠道，任何等级都可用 */
    IN_APP("站内消息");

    private final String label;

    NotifyChannel(String label) {
        this.label = label;
    }

    public String getLabel() {
        return label;
    }
}
