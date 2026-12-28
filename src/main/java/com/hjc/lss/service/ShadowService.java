package com.hjc.lss.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.hjc.lss.domain.entity.Device;
import com.hjc.lss.domain.entity.Gateway;
import com.hjc.lss.domain.entity.Metric;
import com.hjc.lss.infrastructure.telemetry.LatestValueStore;
import com.hjc.lss.mapper.DeviceMapper;
import com.hjc.lss.mapper.GatewayMapper;
import com.hjc.lss.mapper.MetricMapper;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * 设备影子与在线状态（FR-M01-005，BR-010）。
 *
 * <p>“设备影子”在本系统中的落地方式：平台侧保存网关的在线状态、最后心跳时间、
 * 最后一次接入令牌到期时间，以及其下测点的最新值。设备离线时，页面展示影子中的
 * 最后已知状态而不是空白，值班人员才能判断“是设备失联还是环境正常”。</p>
 *
 * <p>离线判定：连续 3 个心跳周期（30 s × 3 = 90 s）未上报即离线，并生成三级告警。</p>
 */
@Service
public class ShadowService {

    private static final Logger log = LoggerFactory.getLogger(ShadowService.class);

    private final GatewayMapper gatewayMapper;
    private final DeviceMapper deviceMapper;
    private final MetricMapper metricMapper;
    private final LatestValueStore latestValueStore;
    private final AlarmService alarmService;
    private final LinkMonitorService linkMonitorService;

    public ShadowService(GatewayMapper gatewayMapper, DeviceMapper deviceMapper, MetricMapper metricMapper,
                         LatestValueStore latestValueStore, AlarmService alarmService,
                         LinkMonitorService linkMonitorService) {
        this.gatewayMapper = gatewayMapper;
        this.deviceMapper = deviceMapper;
        this.metricMapper = metricMapper;
        this.latestValueStore = latestValueStore;
        this.alarmService = alarmService;
        this.linkMonitorService = linkMonitorService;
    }

    /**
     * 刷新影子：收到心跳或任意上行报文时调用。
     *
     * <p>用“收到报文即在线”而不是“只认心跳”，可以避免心跳主题偶发丢包导致误判离线
     * （遥测 5 s 一次，比心跳更可靠）。</p>
     */
    public void refresh(String gwSn) {
        Gateway gateway = gatewayMapper.selectOne(new LambdaQueryWrapper<Gateway>()
                .eq(Gateway::getGwSn, gwSn));
        if (gateway == null) {
            return;
        }
        Gateway update = new Gateway();
        update.setId(gateway.getId());
        update.setOnlineStatus(1);
        update.setLastHeartbeat(LocalDateTime.now());
        gatewayMapper.updateById(update);
        linkMonitorService.onHeartbeat(gwSn);
    }

    /**
     * 扫描离线网关（由定时任务调用）。
     *
     * @param timeoutSeconds 心跳超时秒数（BR-010：90 s）
     * @return 本轮新判定离线的网关数
     */
    public int detectOffline(int timeoutSeconds) {
        LocalDateTime deadline = LocalDateTime.now().minusSeconds(timeoutSeconds);
        List<Gateway> candidates = gatewayMapper.selectList(new LambdaQueryWrapper<Gateway>()
                .eq(Gateway::getOnlineStatus, 1)
                .eq(Gateway::getStatus, 1)
                .and(w -> w.isNull(Gateway::getLastHeartbeat).or().le(Gateway::getLastHeartbeat, deadline)));
        for (Gateway gateway : candidates) {
            Gateway update = new Gateway();
            update.setId(gateway.getId());
            update.setOnlineStatus(0);
            gatewayMapper.updateById(update);
            linkMonitorService.markOffline(gateway.getGwSn());
            alarmService.raiseGatewayOffline(gateway);
            log.warn("网关 {} 心跳超时（最后心跳 {}），判定离线", gateway.getGwSn(), gateway.getLastHeartbeat());
        }
        return candidates.size();
    }

    /** 取设备影子：网关状态 + 各测点最后已知值 */
    public Map<String, Object> shadow(Long gatewayId) {
        Gateway gateway = gatewayMapper.selectById(gatewayId);
        Map<String, Object> result = new LinkedHashMap<>();
        if (gateway == null) {
            return result;
        }
        result.put("gwSn", gateway.getGwSn());
        result.put("onlineStatus", gateway.getOnlineStatus());
        result.put("lastHeartbeat", gateway.getLastHeartbeat());
        result.put("tokenExpire", gateway.getTokenExpire());
        if (gateway.getLastHeartbeat() != null) {
            result.put("offlineSeconds", Duration.between(gateway.getLastHeartbeat(), LocalDateTime.now()).getSeconds());
        }

        List<Device> devices = deviceMapper.selectList(new LambdaQueryWrapper<Device>()
                .eq(Device::getGwId, gatewayId));
        Map<String, Object> values = new HashMap<>();
        for (Device device : devices) {
            List<Metric> metrics = metricMapper.selectList(new LambdaQueryWrapper<Metric>()
                    .eq(Metric::getDevId, device.getId()));
            for (Metric metric : metrics) {
                LatestValueStore.Latest latest = latestValueStore.get(metric.getId());
                values.put(metric.getMetricCode(), latest == null ? null
                        : Map.of("value", latest.value(), "q", latest.quality(), "ts", latest.ts()));
            }
        }
        result.put("metrics", values);
        return result;
    }
}
