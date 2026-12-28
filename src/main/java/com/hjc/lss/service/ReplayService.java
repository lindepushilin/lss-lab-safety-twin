package com.hjc.lss.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.hjc.lss.domain.entity.Device;
import com.hjc.lss.domain.entity.Metric;
import com.hjc.lss.infrastructure.telemetry.TelemetryRepository;
import com.hjc.lss.infrastructure.telemetry.TelemetryRow;
import com.hjc.lss.mapper.DeviceMapper;
import com.hjc.lss.mapper.MetricMapper;
import com.hjc.lss.security.DataScopeGuard;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;

/**
 * 历史回放服务（FR-M04-004）。
 *
 * <p>回放的输入是“实验室 + 时间段 + 步长”，输出是一帧帧快照：
 * 每一帧包含该时刻所有测点的值，前端按帧播放即可看到“当时现场是什么样”。
 * 这与看板实时快照的数据结构一致，前端可复用同一套渲染逻辑。</p>
 *
 * <p>取数策略：按测点分别查原始曲线，再在内存里按步长分桶取“桶内最后一个值”
 * （保持时间顺序，不做平均——平均会把瞬时超限抹平，回放就看不到事故瞬间了）。</p>
 */
@Service
public class ReplayService {

    private final MetricMapper metricMapper;
    private final DeviceMapper deviceMapper;
    private final TelemetryRepository telemetryRepository;
    private final DataScopeGuard dataScopeGuard;

    public ReplayService(MetricMapper metricMapper, DeviceMapper deviceMapper,
                         TelemetryRepository telemetryRepository, DataScopeGuard dataScopeGuard) {
        this.metricMapper = metricMapper;
        this.deviceMapper = deviceMapper;
        this.telemetryRepository = telemetryRepository;
        this.dataScopeGuard = dataScopeGuard;
    }

    /**
     * 生成回放帧。
     *
     * @param labId       实验室（必须已授权）
     * @param from        起始时间
     * @param to          结束时间
     * @param stepSeconds 每帧时间跨度，默认 60 s
     * @return 按时间升序的帧列表；同时返回参与回放的测点编码，供前端画图例
     */
    public ReplayResult timeline(Long labId, LocalDateTime from, LocalDateTime to, int stepSeconds) {
        dataScopeGuard.assertLab(labId);
        if (!to.isAfter(from)) {
            return new ReplayResult(List.of(), List.of());
        }
        int step = Math.max(1, stepSeconds);

        List<Device> devices = deviceMapper.selectList(new LambdaQueryWrapper<Device>()
                .eq(Device::getLabId, labId));
        if (devices.isEmpty()) {
            return new ReplayResult(List.of(), List.of());
        }
        Map<Long, String> deviceCodes = devices.stream()
                .collect(Collectors.toMap(Device::getId, Device::getDevCode));
        List<Metric> metrics = metricMapper.selectList(new LambdaQueryWrapper<Metric>()
                .in(Metric::getDevId, deviceCodes.keySet()).eq(Metric::getStatus, 1));
        if (metrics.isEmpty()) {
            return new ReplayResult(List.of(), List.of());
        }

        // 桶序号 → 该桶内各测点最后值
        Map<Long, Map<String, BigDecimal>> buckets = new LinkedHashMap<>();
        List<String> codes = new ArrayList<>(metrics.size());
        for (Metric metric : metrics) {
            codes.add(metric.getMetricCode());
            List<TelemetryRow> rows = telemetryRepository.queryRaw(metric.getId(), from, to, 20_000);
            for (TelemetryRow row : rows) {
                long bucket = java.time.Duration.between(from, row.ts()).getSeconds() / step;
                buckets.computeIfAbsent(bucket, k -> new LinkedHashMap<>())
                        .put(metric.getMetricCode(), row.val());
            }
        }

        List<ReplayFrame> frames = buckets.entrySet().stream()
                .sorted(Map.Entry.comparingByKey())
                .map(e -> new ReplayFrame(from.plusSeconds(e.getKey() * step), e.getValue()))
                .toList();
        return new ReplayResult(codes, frames);
    }

    /**
     * 回放结果。
     *
     * @param metricCodes 测点编码（图例与取值顺序）
     * @param frames      帧序列
     */
    public record ReplayResult(List<String> metricCodes, List<ReplayFrame> frames) {
    }

    /**
     * 一帧：某时刻的现场快照。
     *
     * @param ts     帧时间
     * @param values 测点编码 → 数值；该帧未上报的测点不出现（前端画“断开”而不是补 0）
     */
    public record ReplayFrame(LocalDateTime ts, Map<String, BigDecimal> values) {
    }
}
