package com.hjc.lss.service;

import com.hjc.lss.domain.enums.NotifyChannel;

/**
 * 告警通知服务（FR-M03-004，BR-004）。
 *
 * <p>按等级路由：一级走企业微信 + 短信 + 大屏，二级走企业微信 + 大屏，三级只发站内消息。
 * 任何渠道失败都要降级而不是抛出异常——告警已经落库，通知失败只影响触达，不能反过来
 * 让告警流程失败（UC-M03-002 异常流 4a）。</p>
 */
public interface NotifyService {

    /**
     * 向指定渠道发送一条告警（SRS 5.3 {@code NotifyService.dispatch}）。
     *
     * @param alarmId 告警 ID
     * @param channel 渠道
     * @return 发送结果，失败时带原因
     */
    NotifyResult dispatch(Long alarmId, NotifyChannel channel);

    /**
     * 按告警等级路由全部渠道，并返回可直接写入 {@code notify_result} 的摘要，
     * 例如“企业微信成功/短信未配置/大屏成功”。
     *
     * @param alarmId 告警 ID
     * @return 通知结果摘要（≤ 100 字符，超出截断）
     */
    String notifyByLevel(Long alarmId);

    /**
     * 单个渠道的发送结果。
     *
     * @param channel 渠道
     * @param success 是否成功
     * @param errMsg  失败原因（成功时为 null）
     */
    record NotifyResult(NotifyChannel channel, boolean success, String errMsg) {
    }
}
