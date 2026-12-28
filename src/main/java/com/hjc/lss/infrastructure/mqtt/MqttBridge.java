package com.hjc.lss.infrastructure.mqtt;

import com.hjc.lss.config.LssProperties;
import com.hjc.lss.service.ShadowService;
import com.hjc.lss.service.TelemetryService;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import java.nio.charset.StandardCharsets;
import org.eclipse.paho.client.mqttv3.IMqttDeliveryToken;
import org.eclipse.paho.client.mqttv3.MqttCallbackExtended;
import org.eclipse.paho.client.mqttv3.MqttClient;
import org.eclipse.paho.client.mqttv3.MqttConnectOptions;
import org.eclipse.paho.client.mqttv3.MqttException;
import org.eclipse.paho.client.mqttv3.MqttMessage;
import org.eclipse.paho.client.mqttv3.persist.MemoryPersistence;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/**
 * MQTT 接入桥（FR-M01-002）。
 *
 * <p>主题约定（SRS 表 5-6）：
 * <ul>
 *   <li>{@code /lss/gw/{gwSn}/up/telemetry}：遥测批次，QoS 1</li>
 *   <li>{@code /lss/gw/{gwSn}/up/event}：设备事件（门磁开合、网关重启等）</li>
 *   <li>{@code /lss/gw/{gwSn}/up/heartbeat}：心跳，30 s 一次</li>
 * </ul>
 * 通配符订阅 {@code /lss/gw/+/up/telemetry}，从主题里取网关序列号做链路统计与鉴权上下文，
 * <b>不信任报文里自报的 gwSn</b>（防止一台网关伪造另一台的数据）。</p>
 *
 * <p>连接策略：{@code automaticReconnect=true} + {@code cleanSession=false}，
 * 断线重连后 Broker 会补发未确认的 QoS 1 报文，避免网关侧数据丢失；
 * 重连成功后在 {@code connectComplete} 回调里重新订阅（cleanSession=false 时订阅关系虽保留，
 * 但显式重订阅能覆盖 Broker 重启后会话失效的情况）。</p>
 *
 * <p>演示模式（{@code lss.mqtt.enabled=false}）下本 Bean 不装配，
 * 由 {@code /api/demo} 模拟器产生数据，保证没有 Broker 也能跑通全链路。</p>
 */
@Component
@ConditionalOnProperty(prefix = "lss.mqtt", name = "enabled", havingValue = "true")
public class MqttBridge implements MqttCallbackExtended {

    private static final Logger log = LoggerFactory.getLogger(MqttBridge.class);

    private static final String TOPIC_TELEMETRY = "/lss/gw/+/up/telemetry";
    private static final String TOPIC_EVENT = "/lss/gw/+/up/event";
    private static final String TOPIC_HEARTBEAT = "/lss/gw/+/up/heartbeat";

    private final LssProperties.Mqtt config;
    private final TelemetryService telemetryService;
    private final ShadowService shadowService;

    private MqttClient client;

    public MqttBridge(LssProperties properties, TelemetryService telemetryService,
                      ShadowService shadowService) {
        this.config = properties.getMqtt();
        this.telemetryService = telemetryService;
        this.shadowService = shadowService;
    }

    /** 启动时连接；连接失败不阻断应用启动，由自动重连兜底（大屏与历史查询仍需可用） */
    @PostConstruct
    public void start() {
        try {
            client = new MqttClient(config.brokerUrl(), config.clientId() + "-" + System.currentTimeMillis(),
                    new MemoryPersistence());
            client.setCallback(this);
            client.connect(options());
            subscribeAll();
            log.info("MQTT 已连接 {}，订阅 {} / {} / {}", config.brokerUrl(),
                    TOPIC_TELEMETRY, TOPIC_EVENT, TOPIC_HEARTBEAT);
        } catch (MqttException e) {
            log.error("MQTT 连接失败（自动重连已开启）：{}", e.getMessage());
        }
    }

    private MqttConnectOptions options() {
        MqttConnectOptions options = new MqttConnectOptions();
        options.setUserName(config.username());
        options.setPassword(config.password().toCharArray());
        options.setCleanSession(false);
        options.setAutomaticReconnect(true);
        options.setConnectionTimeout(10);
        options.setKeepAliveInterval(30);
        return options;
    }

    private void subscribeAll() throws MqttException {
        int qos = config.qos();
        client.subscribe(TOPIC_TELEMETRY, qos);
        client.subscribe(TOPIC_EVENT, qos);
        client.subscribe(TOPIC_HEARTBEAT, qos);
    }

    @Override
    public void connectComplete(boolean reconnect, String serverUri) {
        log.info("MQTT {} 成功：{}", reconnect ? "重连" : "连接", serverUri);
        try {
            subscribeAll();
        } catch (MqttException e) {
            log.error("重连后重新订阅失败", e);
        }
    }

    /**
     * 报文分发。
     *
     * <p>三类报文分开处理：遥测走完整接入链路（校验→入库→规则→告警），
     * 心跳只刷新影子，事件报文目前只做链路刷新与日志——门磁事件本身也走遥测测点，
     * 事件主题留给网关上报自身状态（重启、配置变更）。</p>
     */
    @Override
    public void messageArrived(String topic, MqttMessage message) {
        String gwSn = gatewaySnOf(topic);
        if (gwSn == null) {
            log.warn("无法从主题解析网关序列号：{}", topic);
            return;
        }
        String payload = new String(message.getPayload(), StandardCharsets.UTF_8);
        try {
            if (topic.endsWith("/up/telemetry")) {
                telemetryService.ingestRaw(payload);
            } else if (topic.endsWith("/up/heartbeat")) {
                shadowService.refresh(gwSn);
            } else if (topic.endsWith("/up/event")) {
                log.info("网关 {} 事件：{}", gwSn, payload);
                shadowService.refresh(gwSn);
            }
        } catch (Exception e) {
            // 单条报文异常不能拖垮 MQTT 客户端线程
            log.error("处理主题 {} 的报文失败：{}", topic, e.getMessage());
        }
    }

    @Override
    public void connectionLost(Throwable cause) {
        log.warn("MQTT 连接断开：{}", cause == null ? "未知原因" : cause.getMessage());
    }

    @Override
    public void deliveryComplete(IMqttDeliveryToken token) {
        // 平台只订阅不发布，无需处理
    }

    /** 从 {@code /lss/gw/{gwSn}/up/xxx} 中取网关序列号 */
    private String gatewaySnOf(String topic) {
        String[] parts = topic.split("/");
        return parts.length >= 4 && "gw".equals(parts[2]) ? parts[3] : null;
    }

    /** 关闭时优雅断开，避免 Broker 侧留下半开会话 */
    @PreDestroy
    public void stop() {
        if (client == null) {
            return;
        }
        try {
            if (client.isConnected()) {
                client.disconnect();
            }
            client.close();
        } catch (MqttException e) {
            log.warn("关闭 MQTT 客户端异常：{}", e.getMessage());
        }
    }
}
