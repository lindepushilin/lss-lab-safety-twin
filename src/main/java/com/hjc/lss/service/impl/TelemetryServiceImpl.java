package com.hjc.lss.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.hjc.lss.common.util.JsonUtils;
import com.hjc.lss.domain.dto.AlarmDraft;
import com.hjc.lss.domain.dto.TelemetryBatch;
import com.hjc.lss.domain.entity.Device;
import com.hjc.lss.domain.entity.Gateway;
import com.hjc.lss.domain.entity.Metric;
import com.hjc.lss.domain.entity.Rule;
import com.hjc.lss.domain.vo.IngestResult;
import com.hjc.lss.engine.AlarmEngine;
import com.hjc.lss.infrastructure.telemetry.LatestValueStore;
import com.hjc.lss.infrastructure.telemetry.TelemetryRepository;
import com.hjc.lss.infrastructure.telemetry.TelemetryRow;
import com.hjc.lss.infrastructure.telemetry.TelemetryValidator;
import com.hjc.lss.mapper.DeviceMapper;
import com.hjc.lss.mapper.GatewayMapper;
import com.hjc.lss.mapper.MetricMapper;
import com.hjc.lss.service.AlarmService;
import com.hjc.lss.service.BackfillService;
import com.hjc.lss.service.LinkMonitorService;
import com.hjc.lss.service.RuleService;
import com.hjc.lss.service.TelemetryService;
import com.hjc.lss.service.TwinService;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 遥测接入实现（SRS 5.3 {@code TelemetryListener.onMessage} + {@code TelemetryService.ingest}）。
 *
 * <p>处理流水线（对应 UC-M02-001 基本事件流 3—6）：
 * <pre>
 *   报文校验 → 幂等去重 → 测点归属解析 → 质量校验 → 同秒合并（BR-009）
 *   → 批量写时序库（失败重试 3 次）→ 更新最新值 → 规则判定 → 生成告警
 *   → 推送孪生快照
 * </pre>
 *
 * <p>几个容易被忽略但必须处理的点：
 * <ul>
 *   <li><b>不信任报文里的实验室</b>：labId 一律由网关反查，防止伪造上报污染他人数据；</li>
 *   <li><b>可疑数据不参与告警</b>：q=1 只入库供追溯，不送给规则引擎（否则越量程噪声会刷屏告警）；</li>
 *   <li><b>单条失败不影响整批</b>：某个测点解析失败只记 rejected，其余照常入库。</li>
 * </ul></p>
 */
@Service
public class TelemetryServiceImpl implements TelemetryService {

    private static final Logger log = LoggerFactory.getLogger(TelemetryServiceImpl.class);
    /** 单条报文上限 4 KB（SRS 2.4（3）） */
    private static final int MAX_PAYLOAD_BYTES = 4096;
    /** 时序写入失败重试次数（UC-M02-001 异常流 4a） */
    private static final int WRITE_RETRY = 3;

    private final GatewayMapper gatewayMapper;
    private final DeviceMapper deviceMapper;
    private final MetricMapper metricMapper;
    private final RuleService ruleService;
    private final AlarmEngine alarmEngine;
    private final AlarmService alarmService;
    private final TelemetryValidator validator;
    private final TelemetryRepository telemetryRepository;
    private final LatestValueStore latestValueStore;
    private final BackfillService backfillService;
    private final LinkMonitorService linkMonitorService;
    private final TwinService twinService;

    public TelemetryServiceImpl(GatewayMapper gatewayMapper, DeviceMapper deviceMapper, MetricMapper metricMapper,
                                RuleService ruleService, AlarmEngine alarmEngine, AlarmService alarmService,
                                TelemetryValidator validator, TelemetryRepository telemetryRepository,
                                LatestValueStore latestValueStore, BackfillService backfillService,
                                LinkMonitorService linkMonitorService, TwinService twinService) {
        this.gatewayMapper = gatewayMapper;
        this.deviceMapper = deviceMapper;
        this.metricMapper = metricMapper;
        this.ruleService = ruleService;
        this.alarmEngine = alarmEngine;
        this.alarmService = alarmService;
        this.validator = validator;
        this.telemetryRepository = telemetryRepository;
        this.latestValueStore = latestValueStore;
        this.backfillService = backfillService;
        this.linkMonitorService = linkMonitorService;
        this.twinService = twinService;
    }

    @Override
    public IngestResult ingestRaw(String payload) {
        if (payload == null) {
            return new IngestResult(0, 1, 0, "空报文");
        }
        int bytes = payload.getBytes(StandardCharsets.UTF_8).length;
        if (bytes > MAX_PAYLOAD_BYTES) {
            log.warn("报文超长 {} 字节，已丢弃", bytes);
            return new IngestResult(0, 1, 0, "报文超过 4 KB");
        }
        TelemetryBatch batch;
        try {
            batch = JsonUtils.parse(payload, TelemetryBatch.class);
        } catch (IllegalArgumentException e) {
            return new IngestResult(0, 1, 0, "报文格式错误：" + e.getMessage());
        }
        return ingest(batch);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public IngestResult ingest(TelemetryBatch batch) {
        if (batch == null || batch.gwSn() == null || batch.data() == null || batch.data().isEmpty()) {
            return new IngestResult(0, 1, 0, "报文缺少 gwSn 或 data");
        }
        Gateway gateway = gatewayMapper.selectOne(new LambdaQueryWrapper<Gateway>()
                .eq(Gateway::getGwSn, batch.gwSn()));
        if (gateway == null) {
            return new IngestResult(0, batch.data().size(), 0, "网关未登记");
        }

        // 幂等：同一 gwSn + seq 只受理一次（断网补传会重发）
        if (!backfillService.accept(batch.gwSn(), batch.seq())) {
            log.debug("网关 {} 报文 seq={} 重复，按幂等丢弃", batch.gwSn(), batch.seq());
            return new IngestResult(0, 0, batch.data().size(), "重复报文");
        }

        // 网关下辖设备与测点，一次性载入内存做归属校验（10 台设备以内，开销可忽略）
        Map<String, Device> deviceMap = deviceMapper.selectList(new LambdaQueryWrapper<Device>()
                        .eq(Device::getGwId, gateway.getId()).eq(Device::getStatus, 1))
                .stream().collect(Collectors.toMap(Device::getDevCode, Function.identity()));
        Map<String, Metric> metricMap = deviceMap.isEmpty() ? Map.of()
                : metricMapper.selectList(new LambdaQueryWrapper<Metric>()
                        .in(Metric::getDevId, deviceMap.values().stream().map(Device::getId).toList())
                        .eq(Metric::getStatus, 1))
                .stream().collect(Collectors.toMap(Metric::getMetricCode, Function.identity()));

        LocalDateTime sampleTs = LocalDateTime.ofEpochSecond(batch.ts(), 0, ZoneOffset.ofHours(8));
        LocalDateTime now = LocalDateTime.now();

        int accepted = 0;
        int rejected = 0;
        int expired = 0;
        String firstReason = null;

        // 同一测点同一秒的多条数据合并为均值（BR-009），用 metricId → 累加器 实现
        Map<Long, Accumulator> accumulators = new LinkedHashMap<>();

        for (TelemetryBatch.MetricSample sample : batch.data()) {
            Metric metric = metricMap.get(sample.dev() + "-" + sample.metric());
            if (metric == null) {
                rejected++;
                firstReason = firstReason == null ? "测点未登记：" + sample.dev() + "-" + sample.metric() : firstReason;
                continue;
            }
            LatestValueStore.Latest last = latestValueStore.get(metric.getId());
            TelemetryValidator.ValidationResult result = validator.check(metric, sample.v(), sample.q(),
                    sampleTs, now, last == null ? null : last.value());
            if (!result.accepted()) {
                rejected++;
                expired++;
                firstReason = firstReason == null ? result.reason() : firstReason;
                continue;
            }
            if (result.suspect()) {
                log.debug("测点 {} 数据可疑：{}", metric.getMetricCode(), result.reason());
            }
            accumulators.computeIfAbsent(metric.getId(), k -> new Accumulator(metric, sampleTs))
                    .add(sample.v(), result.quality());
            accepted++;
        }

        if (accumulators.isEmpty()) {
            linkMonitorService.onPayload(batch.gwSn(), 0, rejected, expired,
                    java.time.Duration.between(sampleTs, now).getSeconds());
            return new IngestResult(0, rejected, 0, firstReason);
        }

        // 组装待写行：q 取该秒内最差质量位（有一条可疑就整体标可疑，宁严不宽）
        List<TelemetryRow> rows = new ArrayList<>(accumulators.size());
        accumulators.forEach((metricId, acc) -> rows.add(new TelemetryRow(metricId, gateway.getLabId(),
                sampleTs, BigDecimal.valueOf(acc.average()), acc.quality())));

        boolean written = writeWithRetry(rows);
        if (!written) {
            linkMonitorService.onPayload(batch.gwSn(), 0, rejected + rows.size(), expired,
                    java.time.Duration.between(sampleTs, now).getSeconds());
            return new IngestResult(0, rejected + rows.size(), 0, "时序库写入失败");
        }
        // 写入成功后才更新最新值，保证“看到的值一定是入库成功的值”
        for (TelemetryRow row : rows) {
            latestValueStore.update(row.metricId(), row.val(), row.q(), row.ts());
        }

        // 规则判定：只对正常数据判定，可疑数据不产生告警
        Map<String, Double> labVars = labVariables(gateway.getLabId());
        for (TelemetryRow row : rows) {
            Accumulator acc = accumulators.get(row.metricId());
            Metric metric = acc.metric;
            if (row.q() == 0) {
                List<Rule> rules = ruleService.rulesOf(metric.getId());
                if (!rules.isEmpty()) {
                    TelemetryBatch.MetricSample sample = new TelemetryBatch.MetricSample(
                            deviceMap.entrySet().stream()
                                    .filter(e -> e.getValue().getId().equals(metric.getDevId()))
                                    .map(Map.Entry::getKey).findFirst().orElse("-"),
                            devSuffix(metric), row.val().doubleValue(), row.q());
                    List<AlarmDraft> drafts = alarmEngine.evaluate(sample, metric, gateway.getLabId(),
                            rules, labVars, row.ts());
                    drafts.forEach(alarmService::raise);
                }
            }
            // 当前测点的最新值同步进变量表，供同批次其他复合规则使用
            labVars.put(devSuffix(metric), row.val().doubleValue());
        }

        linkMonitorService.onPayload(batch.gwSn(), rows.size(), rejected, expired,
                java.time.Duration.between(sampleTs, now).getSeconds());
        // 大屏增量推送：一批数据只推一次，避免 30 个测点推 30 次
        twinService.pushSnapshot(gateway.getLabId());

        return new IngestResult(rows.size(), rejected, 0, firstReason);
    }

    /** 写时序库，失败按 3 次短重试；仍失败返回 false，由上层计入“存储异常” */
    private boolean writeWithRetry(List<TelemetryRow> rows) {
        for (int attempt = 1; attempt <= WRITE_RETRY; attempt++) {
            try {
                telemetryRepository.batchInsert(rows);
                return true;
            } catch (RuntimeException e) {
                log.warn("时序写入失败（第 {}/{} 次）：{}", attempt, WRITE_RETRY, e.getMessage());
            }
        }
        return false;
    }

    /** 组装实验室变量表：物理量后缀 → 最新值，用于复合条件跨测点判断 */
    private Map<String, Double> labVariables(Long labId) {
        Map<String, Double> vars = new HashMap<>();
        List<Device> devices = deviceMapper.selectList(new LambdaQueryWrapper<Device>()
                .eq(Device::getLabId, labId).eq(Device::getStatus, 1));
        if (devices.isEmpty()) {
            return vars;
        }
        List<Metric> metrics = metricMapper.selectList(new LambdaQueryWrapper<Metric>()
                .in(Metric::getDevId, devices.stream().map(Device::getId).toList()).eq(Metric::getStatus, 1));
        for (Metric metric : metrics) {
            LatestValueStore.Latest latest = latestValueStore.get(metric.getId());
            if (latest != null) {
                vars.put(devSuffix(metric), latest.value().doubleValue());
            }
        }
        return vars;
    }

    /** 测点物理量后缀：TH-01-temp → temp */
    private String devSuffix(Metric metric) {
        String code = metric.getMetricCode();
        return code.substring(code.lastIndexOf('-') + 1);
    }

    /** 同一测点同一秒内的累加器，用于 BR-009 的均值聚合 */
    private static class Accumulator {
        private final Metric metric;
        private final LocalDateTime ts;
        private double sum;
        private int count;
        private int quality;

        private Accumulator(Metric metric, LocalDateTime ts) {
            this.metric = metric;
            this.ts = ts;
        }

        private void add(double value, int q) {
            sum += value;
            count++;
            quality = Math.max(quality, q);
        }

        private double average() {
            return count == 0 ? 0 : sum / count;
        }

        private int quality() {
            return quality;
        }
    }
}
