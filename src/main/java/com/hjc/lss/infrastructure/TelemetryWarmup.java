package com.hjc.lss.infrastructure;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.hjc.lss.domain.entity.Device;
import com.hjc.lss.domain.entity.Metric;
import com.hjc.lss.infrastructure.telemetry.LatestValueStore;
import com.hjc.lss.infrastructure.telemetry.TelemetryRepository;
import com.hjc.lss.infrastructure.telemetry.TelemetryRow;
import com.hjc.lss.mapper.DeviceMapper;
import com.hjc.lss.mapper.MetricMapper;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

/**
 * 遥测历史回填（仅 local profile，{@code lss.demo.warmup=true} 时生效）。
 *
 * <p>解决一个很实际的问题：文件库第一次启动时 {@code t_telemetry} 是空的，
 * 打开看板点曲线会是一条空线，答辩演示第一眼就像"没跑起来"。
 * 这里在启动时按 1 分钟一个点回填最近 2 小时的数据（7 个测点 × 120 点 ≈ 840 行），
 * 数值按物理量给出贴近真实的波形，时间戳就是真实的过去两小时。</p>
 *
 * <p>两个刻意的设计：
 * <ul>
 *   <li><b>不经过规则引擎</b>：回填数据不应产生告警，否则一启动就冒出几十条假警；</li>
 *   <li><b>只写一次</b>：库里已有数据就跳过，避免重启后曲线被重复覆盖成一堆重叠点。</li>
 * </ul></p>
 */
@Component
@Profile("local")
@Order(2)
public class TelemetryWarmup implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(TelemetryWarmup.class);

    /** 回填时长（分钟）：看板默认展示近 2 小时 */
    private static final int WARMUP_MINUTES = 120;

    private final MetricMapper metricMapper;
    private final DeviceMapper deviceMapper;
    private final TelemetryRepository telemetryRepository;
    private final LatestValueStore latestValueStore;
    private final boolean enabled;

    private final Random random = new Random(20260101L);

    public TelemetryWarmup(MetricMapper metricMapper, DeviceMapper deviceMapper,
                           TelemetryRepository telemetryRepository, LatestValueStore latestValueStore,
                           @Value("${lss.demo.warmup:false}") boolean enabled) {
        this.metricMapper = metricMapper;
        this.deviceMapper = deviceMapper;
        this.telemetryRepository = telemetryRepository;
        this.latestValueStore = latestValueStore;
        this.enabled = enabled;
    }

    @Override
    public void run(ApplicationArguments args) {
        if (!enabled) {
            return;
        }
        LocalDateTime now = LocalDateTime.now();
        List<Metric> metrics = metricMapper.selectList(new LambdaQueryWrapper<Metric>().eq(Metric::getStatus, 1));
        if (metrics.isEmpty()) {
            return;
        }
        var deviceMap = deviceMapper.selectList(null).stream()
                .collect(Collectors.toMap(Device::getId, Function.identity()));

        int total = 0;
        for (Metric metric : metrics) {
            Device device = deviceMap.get(metric.getDevId());
            if (device == null || device.getLabId() == null) {
                continue;
            }
            // 已有数据就跳过：避免重启后重复回填
            long existed = telemetryRepository.queryRaw(metric.getId(), now.minusDays(1), now, 1).size();
            if (existed > 0) {
                continue;
            }
            List<TelemetryRow> rows = new ArrayList<>(WARMUP_MINUTES);
            for (int i = WARMUP_MINUTES; i >= 1; i--) {
                LocalDateTime ts = now.minusMinutes(i).withNano(0);
                double value = value(metric.getMetricCode(), i);
                rows.add(new TelemetryRow(metric.getId(), device.getLabId(), ts,
                        BigDecimal.valueOf(value).setScale(3, RoundingMode.HALF_UP), 0));
            }
            total += telemetryRepository.batchInsert(rows);
            latestValueStore.update(metric.getId(), rows.get(rows.size() - 1).val(), 0,
                    rows.get(rows.size() - 1).ts());
        }
        if (total > 0) {
            log.info("已回填最近 {} 分钟遥测 {} 行，看板与曲线开箱即有数据", WARMUP_MINUTES, total);
        }
    }

    /**
     * 按物理量给出贴近真实的波形。
     *
     * @param code      测点编码，如 TH-01-temp
     * @param minutesAgo 距当前多少分钟（用于形成日周期趋势）
     */
    private double value(String code, int minutesAgo) {
        String suffix = code.substring(code.lastIndexOf('-') + 1);
        double noise = (random.nextDouble() - 0.5) * 0.6;
        return switch (suffix) {
            case "temp" -> 23.5 + 1.8 * Math.sin(minutesAgo / 18.0) + noise;
            case "humi" -> 46 + 6 * Math.sin(minutesAgo / 23.0) + noise * 2;
            case "smoke" -> 0.018 + 0.004 * Math.abs(Math.sin(minutesAgo / 31.0)) + noise * 0.001;
            case "gas" -> 5.0 + 1.6 * Math.sin(minutesAgo / 27.0) + noise;
            case "door" -> 0.0;
            default -> 0.0;
        };
    }
}
