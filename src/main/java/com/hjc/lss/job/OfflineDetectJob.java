package com.hjc.lss.job;

import com.hjc.lss.config.LssProperties;
import com.hjc.lss.service.ShadowService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 网关离线检测任务（BR-010）。
 *
 * <p>心跳周期 30 s，连续 3 个周期（{@code lss.alarm.gateway-offline-seconds}，默认 90 s）
 * 未收到任何上行报文即判定离线，生成三级告警并在孪生大屏把网关标灰。</p>
 *
 * <p>为什么用 30 s 扫而不是“心跳超时事件”：MQTT 侧没有可靠的超时事件，
 * 轮询比依赖 Broker 的遗嘱消息更可控（遗嘱消息只在 TCP 断开时触发，
 * 网关死机但 TCP 未断的情况会漏判）。</p>
 */
@Component
public class OfflineDetectJob {

    private static final Logger log = LoggerFactory.getLogger(OfflineDetectJob.class);

    private final ShadowService shadowService;
    private final LssProperties properties;

    public OfflineDetectJob(ShadowService shadowService, LssProperties properties) {
        this.shadowService = shadowService;
        this.properties = properties;
    }

    /** 每 30 s 扫描一次心跳表 */
    @Scheduled(fixedDelay = 30_000, initialDelay = 20_000)
    public void run() {
        try {
            int offline = shadowService.detectOffline(properties.getAlarm().gatewayOfflineSeconds());
            if (offline > 0) {
                log.warn("本轮判定离线网关 {} 个", offline);
            }
        } catch (Exception e) {
            log.error("离线检测任务执行失败", e);
        }
    }
}
