package com.hjc.lss.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.hjc.lss.domain.entity.Device;
import com.hjc.lss.domain.entity.Metric;
import com.hjc.lss.domain.vo.MetricCurveVO;
import com.hjc.lss.domain.vo.MetricLatestVO;
import com.hjc.lss.infrastructure.telemetry.LatestValueStore;
import com.hjc.lss.infrastructure.telemetry.TelemetryRepository;
import com.hjc.lss.infrastructure.telemetry.TelemetryRow;
import com.hjc.lss.mapper.DeviceMapper;
import com.hjc.lss.mapper.MetricMapper;
import com.hjc.lss.security.DataScopeGuard;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;

/**
 * 实时看板服务（FR-M03-001）。
 *
 * <p>看板只做两件事：给出“当前值 + 状态灯”，以及“近 2 小时曲线”。
 * 当前值读内存缓存（0 次数据库查询），曲线按粒度选择原始表或降采样表，
 * 保证 24 小时查询返回约 1440 点、耗时 ≤ 1.5 s。</p>
 */
@Service
public class DashboardService {

    private final MetricMapper metricMapper;
    private final DeviceMapper deviceMapper;
    private final LatestValueStore latestValueStore;
    private final TelemetryRepository telemetryRepository;
    private final AlarmService alarmService;
    private final DataScopeGuard dataScopeGuard;

    public DashboardService(MetricMapper metricMapper, DeviceMapper deviceMapper,
                            LatestValueStore latestValueStore, TelemetryRepository telemetryRepository,
                            AlarmService alarmService, DataScopeGuard dataScopeGuard) {
        this.metricMapper = metricMapper;
        this.deviceMapper = deviceMapper;
        this.latestValueStore = latestValueStore;
        this.telemetryRepository = telemetryRepository;
        this.alarmService = alarmService;
        this.dataScopeGuard = dataScopeGuard;
    }

    /** 某实验室全部测点的当前值；labId 为空时返回当前用户可见的全部实验室 */
    public List<MetricLatestVO> latest(Long labId) {
        List<Long> visible = dataScopeGuard.visibleLabs();
        if (labId != null) {
            dataScopeGuard.assertLab(labId);
        }
        List<Device> devices = deviceMapper.selectList(new LambdaQueryWrapper<Device>()
                .eq(labId != null, Device::getLabId, labId)
                .in(visible != null, Device::getLabId, visible)
                .eq(Device::getStatus, 1));
        if (devices.isEmpty()) {
            return List.of();
        }
        Map<Long, Device> deviceMap = devices.stream()
                .collect(Collectors.toMap(Device::getId, Function.identity()));
        List<Metric> metrics = metricMapper.selectList(new LambdaQueryWrapper<Metric>()
                .in(Metric::getDevId, deviceMap.keySet()).eq(Metric::getStatus, 1)
                .orderByAsc(Metric::getMetricCode));
        Map<Long, Integer> levels = alarmService.openLevelByMetric(labId);

        List<MetricLatestVO> result = new ArrayList<>(metrics.size());
        for (Metric metric : metrics) {
            Device device = deviceMap.get(metric.getDevId());
            LatestValueStore.Latest latest = latestValueStore.get(metric.getId());
            result.add(new MetricLatestVO(metric.getId(), metric.getMetricCode(),
                    device == null ? "-" : device.getDevCode(), metric.getName(), metric.getUnit(),
                    latest == null ? null : latest.value(),
                    latest == null ? 1 : latest.quality(),
                    latest == null ? null : latest.ts(),
                    levels.getOrDefault(metric.getId(), 0),
                    metric.getCoordX(), metric.getCoordY()));
        }
        return result;
    }

    /**
     * 历史曲线。
     *
     * @param metricId    测点 ID
     * @param minutes     时间跨度（分钟）：120 → 原始点，1440 → 1 分钟降采样
     * @param granularity 粒度：raw / 1m
     */
    public MetricCurveVO curve(Long metricId, int minutes, String granularity) {
        Metric metric = metricMapper.selectById(metricId);
        if (metric == null) {
            return new MetricCurveVO(metricId, "-", "-", null, granularity, List.of());
        }
        Device device = deviceMapper.selectById(metric.getDevId());
        dataScopeGuard.assertLab(device == null ? null : device.getLabId());

        LocalDateTime to = LocalDateTime.now();
        LocalDateTime from = to.minusMinutes(minutes);
        List<TelemetryRow> rows = "1m".equalsIgnoreCase(granularity)
                ? telemetryRepository.queryDownsampled(metricId, from, to)
                : telemetryRepository.queryRaw(metricId, from, to, 2000);
        List<MetricCurveVO.Point> points = rows.stream()
                .map(r -> new MetricCurveVO.Point(r.ts(), r.val() == null
                        ? BigDecimal.ZERO : r.val(), r.q()))
                .toList();
        return new MetricCurveVO(metricId, metric.getMetricCode(), metric.getName(),
                metric.getUnit(), granularity, points);
    }
}
