package com.hjc.lss.service.impl;

import com.hjc.lss.config.LssProperties;
import com.hjc.lss.domain.entity.Alarm;
import com.hjc.lss.domain.entity.Lab;
import com.hjc.lss.domain.entity.Metric;
import com.hjc.lss.domain.enums.AlarmLevel;
import com.hjc.lss.domain.enums.NotifyChannel;
import com.hjc.lss.infrastructure.ws.AlarmWebSocketHandler;
import com.hjc.lss.mapper.AlarmMapper;
import com.hjc.lss.mapper.LabMapper;
import com.hjc.lss.mapper.MetricMapper;
import com.hjc.lss.service.NotifyService;
import java.time.Duration;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;

/**
 * 通知服务实现。
 *
 * <p>三种渠道的落地方式：
 * <ul>
 *   <li><b>企业微信</b>：POST markdown 到机器人 Webhook，超时 3 s，失败重试 2 次；</li>
 *   <li><b>短信</b>：POST 短信服务商 API，仅一级告警；单号码日限由服务商侧控制；</li>
 *   <li><b>大屏</b>：走 WebSocket 广播，前端播放提示音并闪烁点位。</li>
 * </ul>
 *
 * <p>未配置 Webhook / 短信地址时直接判为“通道未开通”，并降级为站内消息（写日志 + 大屏提示），
 * 同时在 {@code notify_result} 中如实记录，验收时可据此说明降级行为。</p>
 */
@Service
public class NotifyServiceImpl implements NotifyService {

    private static final Logger log = LoggerFactory.getLogger(NotifyServiceImpl.class);
    private static final DateTimeFormatter TIME_FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private final LssProperties props;
    private final AlarmMapper alarmMapper;
    private final MetricMapper metricMapper;
    private final LabMapper labMapper;
    private final AlarmWebSocketHandler alarmChannel;
    private final RestClient http;

    public NotifyServiceImpl(LssProperties props, AlarmMapper alarmMapper, MetricMapper metricMapper,
                             LabMapper labMapper, AlarmWebSocketHandler alarmChannel) {
        this.props = props;
        this.alarmMapper = alarmMapper;
        this.metricMapper = metricMapper;
        this.labMapper = labMapper;
        this.alarmChannel = alarmChannel;
        // 统一超时：连接 2 s、读取 3 s，避免通知线程被慢网关拖死
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(2000);
        factory.setReadTimeout(props.getNotify().timeoutMs());
        this.http = RestClient.builder().requestFactory(factory).build();
    }

    @Override
    public NotifyResult dispatch(Long alarmId, NotifyChannel channel) {
        Alarm alarm = alarmMapper.selectById(alarmId);
        if (alarm == null) {
            return new NotifyResult(channel, false, "告警不存在");
        }
        return switch (channel) {
            case WECOM -> sendWeCom(alarm);
            case SMS -> sendSms(alarm);
            case SCREEN -> pushScreen(alarm);
            case IN_APP -> sendInApp(alarm);
        };
    }

    @Override
    public String notifyByLevel(Long alarmId) {
        Alarm alarm = alarmMapper.selectById(alarmId);
        if (alarm == null) {
            return "告警不存在";
        }
        List<NotifyChannel> channels = new ArrayList<>();
        switch (AlarmLevel.of(alarm.getAlarmLevel())) {
            case L1 -> {
                channels.add(NotifyChannel.WECOM);
                channels.add(NotifyChannel.SMS);
                channels.add(NotifyChannel.SCREEN);
            }
            case L2 -> {
                channels.add(NotifyChannel.WECOM);
                channels.add(NotifyChannel.SCREEN);
            }
            case L3 -> channels.add(NotifyChannel.IN_APP);
        }

        List<String> summary = new ArrayList<>();
        for (NotifyChannel channel : channels) {
            NotifyResult result = dispatch(alarmId, channel);
            summary.add(result.success()
                    ? channel.getLabel() + "成功"
                    : channel.getLabel() + "失败(" + result.errMsg() + ")");
            // 一级告警任一渠道失败，补一条站内消息兜底，保证“至少有一个渠道触达”
            if (!result.success() && channels.size() > 1) {
                dispatch(alarmId, NotifyChannel.IN_APP);
            }
        }
        String text = String.join(" / ", summary);
        return text.length() > 100 ? text.substring(0, 100) : text;
    }

    // ------------------------------------------------------------------ 各渠道实现

    /** 企业微信机器人：markdown 消息，单条 ≤ 4096 字节 */
    private NotifyResult sendWeCom(Alarm alarm) {
        String webhook = props.getNotify().wecomWebhook();
        if (webhook == null || webhook.isBlank()) {
            log.debug("企业微信未配置，告警 {} 降级为站内消息", alarm.getAlarmNo());
            return new NotifyResult(NotifyChannel.WECOM, false, "通道未配置");
        }
        String content = buildMarkdown(alarm);
        Map<String, Object> body = Map.of("msgtype", "markdown",
                "markdown", Map.of("content", content));
        for (int attempt = 0; attempt <= props.getNotify().retryTimes(); attempt++) {
            try {
                http.post().uri(webhook).contentType(MediaType.APPLICATION_JSON)
                        .body(body).retrieve().toBodilessEntity();
                return new NotifyResult(NotifyChannel.WECOM, true, null);
            } catch (Exception e) {
                log.warn("企业微信发送失败（第 {} 次）：{}", attempt + 1, e.getMessage());
            }
        }
        return new NotifyResult(NotifyChannel.WECOM, false, "重试 2 次仍失败");
    }

    /** 短信网关：仅一级告警调用；未开通时降级 */
    private NotifyResult sendSms(Alarm alarm) {
        String url = props.getNotify().smsUrl();
        if (url == null || url.isBlank()) {
            return new NotifyResult(NotifyChannel.SMS, false, "通道未配置");
        }
        Metric metric = metricMapper.selectById(alarm.getMetricId());
        Map<String, Object> body = Map.of(
                "template", "LSS_ALARM_L1",
                "params", List.of(alarm.getAlarmNo(), metric == null ? "-" : metric.getName(),
                        String.valueOf(alarm.getTriggerValue())));
        for (int attempt = 0; attempt <= props.getNotify().retryTimes(); attempt++) {
            try {
                http.post().uri(url).contentType(MediaType.APPLICATION_JSON)
                        .body(body).retrieve().toBodilessEntity();
                return new NotifyResult(NotifyChannel.SMS, true, null);
            } catch (Exception e) {
                log.warn("短信发送失败（第 {} 次）：{}", attempt + 1, e.getMessage());
            }
        }
        return new NotifyResult(NotifyChannel.SMS, false, "重试 2 次仍失败");
    }

    /** 大屏：WebSocket 广播，前端据此闪烁点位并播放提示音（1 s 内到达） */
    private NotifyResult pushScreen(Alarm alarm) {
        try {
            alarmChannel.broadcast("ALARM", Map.of(
                    "alarmId", alarm.getId(),
                    "alarmNo", alarm.getAlarmNo(),
                    "labId", alarm.getLabId(),
                    "metricId", alarm.getMetricId(),
                    "level", alarm.getAlarmLevel(),
                    "color", AlarmLevel.of(alarm.getAlarmLevel()).getColor(),
                    "alarmTime", alarm.getAlarmTime().format(TIME_FORMAT)));
            return new NotifyResult(NotifyChannel.SCREEN, true, null);
        } catch (Exception e) {
            return new NotifyResult(NotifyChannel.SCREEN, false, "推送异常");
        }
    }

    /** 站内消息：最低保障渠道，写日志并广播一条提醒 */
    private NotifyResult sendInApp(Alarm alarm) {
        log.info("[站内消息] {} {} 触发{}告警，实测 {}",
                alarm.getAlarmNo(), alarm.getLabId(), AlarmLevel.of(alarm.getAlarmLevel()).getLabel(),
                alarm.getTriggerValue());
        alarmChannel.broadcast("NOTICE", Map.of("alarmId", alarm.getId(), "alarmNo", alarm.getAlarmNo()));
        return new NotifyResult(NotifyChannel.IN_APP, true, null);
    }

    /** 告警正文：编号、实验室、测点、等级、实测值、阈值、时间、处置入口 */
    private String buildMarkdown(Alarm alarm) {
        Metric metric = metricMapper.selectById(alarm.getMetricId());
        Lab lab = labMapper.selectById(alarm.getLabId());
        AlarmLevel level = AlarmLevel.of(alarm.getAlarmLevel());
        String unit = metric == null || metric.getUnit() == null ? "" : metric.getUnit();
        return String.format("""
                ## %s 实验室安全告警
                > 告警编号：%s
                > 实验室：%s
                > 测点：%s
                > 实测值：%s%s（阈值 %s%s）
                > 发生时间：%s
                请责任人在 10 分钟内确认并处置，超时将自动升级。
                """,
                level.getLabel(), alarm.getAlarmNo(),
                lab == null ? "-" : lab.getLabName(),
                metric == null ? "-" : metric.getName(),
                alarm.getTriggerValue(), unit,
                alarm.getThresholdValue() == null ? "-" : alarm.getThresholdValue(), unit,
                alarm.getAlarmTime().format(TIME_FORMAT));
    }
}
