package com.hjc.lss.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.hjc.lss.config.LssProperties;
import com.hjc.lss.domain.dto.TelemetryBatch;
import com.hjc.lss.domain.entity.Alarm;
import com.hjc.lss.domain.entity.Device;
import com.hjc.lss.domain.entity.Gateway;
import com.hjc.lss.domain.entity.Lab;
import com.hjc.lss.domain.entity.Metric;
import com.hjc.lss.domain.entity.Rule;
import com.hjc.lss.domain.vo.IngestResult;
import com.hjc.lss.domain.vo.InjectSpecVO;
import com.hjc.lss.domain.vo.MetricSpecVO;
import com.hjc.lss.infrastructure.telemetry.LatestValueStore;
import com.hjc.lss.mapper.AlarmMapper;
import com.hjc.lss.mapper.DeviceMapper;
import com.hjc.lss.mapper.GatewayMapper;
import com.hjc.lss.mapper.LabMapper;
import com.hjc.lss.mapper.MetricMapper;
import com.hjc.lss.mapper.RuleMapper;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

/**
 * 网关模拟器（演示 / 本地数据源演示共用）。
 *
 * <p>把“造一批报文”的逻辑从 Controller 抽出来，好处是同一个入口既可以被
 * {@code POST /api/demo/simulate} 手动触发（答辩演示越限告警），
 * 也可以被 {@link com.hjc.lss.job.DemoPulseJob} 每 10 秒自动调用
 * （让数据时间戳始终是“现在”）。</p>
 *
 * <p>关键点：模拟报文不直接写库，而是走 {@link TelemetryService#ingest}，
 * 也就是和真实 MQTT 上报<b>完全同一条链路</b>——校验、限频、规则判定、告警合并、
 * 孪生推送全部真实执行。所以库里看到的数据都是业务代码算出来的。</p>
 *
 * <h3>保持注入（hold）机制</h3>
 * <p>为什么需要：自动脉冲每 10 秒把全部测点刷回正常基线，于是带持续时间的规则
 * ——门磁 {@code door > 0.5 && duration >= 30}、温度二级 {@code temp > 35 && duration >= 60}、
 * 湿度二级 {@code humi > 80 && duration >= 300}——在演练台上<b>永远触发不了</b>：
 * 第 10 秒刚命中，第 20 秒就被基线冲掉，{@link com.hjc.lss.engine.DurationTracker}
 * 的连续计时随之中断。</p>
 *
 * <p>解决办法不是改规则引擎（那会污染真实判定逻辑），而是在“造报文”这一层加一层
 * 覆盖：某测点被设为保持后，脉冲生成的采样值优先取保持值，直到保持到期或被释放。
 * 这样规则引擎看到的仍然是一串真实的连续越限采样，duration 正常累计，
 * 三级/二级告警能真实产生，且到期后自动回落，不需要人工守着释放。</p>
 */
@Service
public class DemoSimulator {

    /** 报文序号自增，避免被幂等校验当成重复报文丢弃 */
    private static final AtomicLong SEQ = new AtomicLong(System.currentTimeMillis() % 100000);

    /** 单次保持注入的上限：防止忘记释放，把演示环境长期锁在越限态 */
    public static final int MAX_HOLD_SECONDS = 900;

    /** 表达式里的比较：变量名 比较符 数字（duration 条件单独解析） */
    private static final Pattern CMP =
            Pattern.compile("([A-Za-z_]\\w*)\\s*(>=|<=|==|>|<)\\s*(-?\\d+(?:\\.\\d+)?)");

    private static final Pattern DURATION =
            Pattern.compile("duration\\s*>=\\s*(\\d+)");

    private final GatewayMapper gatewayMapper;
    private final DeviceMapper deviceMapper;
    private final MetricMapper metricMapper;
    private final RuleMapper ruleMapper;
    private final LabMapper labMapper;
    private final AlarmMapper alarmMapper;
    private final TelemetryService telemetryService;
    private final ShadowService shadowService;
    private final LatestValueStore latestValueStore;
    private final LssProperties props;
    private final int pulseSeconds;

    /** labId → (metricId → 保持值)；只在内存里，重启即失效，避免脏状态拖累下一次答辩 */
    private final Map<Long, Map<Long, Hold>> holds = new ConcurrentHashMap<>();

    public DemoSimulator(GatewayMapper gatewayMapper, DeviceMapper deviceMapper, MetricMapper metricMapper,
                         RuleMapper ruleMapper, LabMapper labMapper, AlarmMapper alarmMapper,
                         TelemetryService telemetryService, ShadowService shadowService,
                         LatestValueStore latestValueStore, LssProperties props,
                         @Value("${lss.demo.pulse-seconds:10}") int pulseSeconds) {
        this.gatewayMapper = gatewayMapper;
        this.deviceMapper = deviceMapper;
        this.metricMapper = metricMapper;
        this.ruleMapper = ruleMapper;
        this.labMapper = labMapper;
        this.alarmMapper = alarmMapper;
        this.telemetryService = telemetryService;
        this.shadowService = shadowService;
        this.latestValueStore = latestValueStore;
        this.props = props;
        this.pulseSeconds = pulseSeconds;
    }

    /* ==================== 一、造报文并走进真实接入链路 ==================== */

    /**
     * 模拟一个实验室的一批上报。
     *
     * @param labId 实验室，为空时取第一个有网关的实验室
     * @param scene normal / smoke / temp / gas / door
     */
    public IngestResult simulate(Long labId, String scene) {
        Long targetLab = labId != null ? labId : firstLabId();
        if (targetLab == null) {
            return new IngestResult(0, 0, 0, "没有可用实验室");
        }
        List<Device> devices = activeDevices(targetLab);
        if (devices.isEmpty()) {
            return new IngestResult(0, 0, 0, "该实验室没有设备");
        }
        List<Metric> metrics = activeMetrics(devices);
        // 保持中的测点优先取保持值：这就是 duration 类规则能触发的关键
        List<TelemetryBatch.MetricSample> samples =
                buildSamples(targetLab, devices, metrics, scene, null, null, true);
        return dispatch(devices, samples);
    }

    /**
     * 按测点注入（演练台剧本与手动注入共用）：只覆盖点名的测点，其余走正常基线。
     *
     * @param labId     实验室
     * @param overrides 测点 ID → 注入值
     * @param quality   测点 ID → 质量位（0 正常 / 1 可疑），可为 null
     * @param badMetric  兼容旧剧本的单个可疑测点，可为 null
     * @param holdSeconds 保持秒数：&gt;0 时该值在到期前不会被自动脉冲冲掉
     */
    public IngestResult inject(Long labId, Map<Long, Double> overrides, Map<Long, Integer> quality,
                               Long badMetric, int holdSeconds) {
        Long targetLab = labId != null ? labId : firstLabId();
        if (targetLab == null) {
            return new IngestResult(0, 0, 0, "没有可用实验室");
        }
        List<Device> devices = activeDevices(targetLab);
        if (devices.isEmpty()) {
            return new IngestResult(0, 0, 0, "该实验室没有设备");
        }
        List<Metric> metrics = activeMetrics(devices);
        Map<Long, Metric> metricById = metrics.stream()
                .collect(Collectors.toMap(Metric::getId, Function.identity()));

        Map<Long, Integer> q = quality == null ? new HashMap<>() : new HashMap<>(quality);
        if (badMetric != null) {
            q.put(badMetric, 1);
        }

        // 写保持：命名了值的测点用注入值，只命名了质量位的测点用正常基线值
        if (holdSeconds > 0) {
            Map<Long, Double> ov = overrides == null ? Map.of() : overrides;
            java.util.Set<Long> keys = new java.util.LinkedHashSet<>(ov.keySet());
            keys.addAll(q.keySet());
            for (Long metricId : keys) {
                Metric m = metricById.get(metricId);
                if (m == null) {
                    continue;
                }
                Double v = ov.get(metricId);
                double val = v != null ? v : baseline(suffixOf(m));
                putHold(targetLab, metricId, val, q.getOrDefault(metricId, 0), holdSeconds);
            }
        }

        List<TelemetryBatch.MetricSample> samples = buildSamples(
                targetLab, devices, metrics, "normal", overrides, q, true);
        return dispatch(devices, samples);
    }

    /** 兼容旧调用（剧本只传 values + badMetricId，不保持） */
    public IngestResult inject(Long labId, Map<Long, Double> overrides, Long badMetricId) {
        return inject(labId, overrides, null, badMetricId, 0);
    }

    /**
     * 释放保持并立刻回一次基线。
     *
     * <p>只释放指定测点；metricIds 为空表示释放该实验室全部保持。
     * 释放后马上注入一次正常值，操作者不用等下一轮脉冲就能看到数值回落。</p>
     */
    public IngestResult release(Long labId, List<Long> metricIds) {
        Long targetLab = labId != null ? labId : firstLabId();
        if (targetLab == null) {
            return new IngestResult(0, 0, 0, "没有可用实验室");
        }
        Map<Long, Hold> h = holds.get(targetLab);
        if (h != null) {
            if (metricIds == null || metricIds.isEmpty()) {
                h.clear();
            } else {
                metricIds.forEach(h::remove);
            }
        }
        return inject(targetLab, Map.of(), Map.of(), null, 0);
    }

    /** 清空保持（一键复位的收尾动作） */
    public void clearHolds(Long labId) {
        if (labId == null) {
            holds.clear();
        } else {
            holds.remove(labId);
        }
    }

    /* ==================== 二、注入规格（给前端画刻度用） ==================== */

    /**
     * 某实验室的注入规格：量程、分级阈值、当前值、质量位、保持剩余秒数。
     *
     * <p>阈值从 {@code t_rule.expression} 解析，不写死在前端——
     * 否则一旦规则改了（比如 A304 高温炉把一级阈值从 60 收窄到 55），
     * 面板刻度就会和实际判定对不上，演示时说的和系统做的变成两回事。</p>
     */
    public InjectSpecVO spec(Long labId) {
        Long targetLab = labId != null ? labId : firstLabId();
        Lab lab = targetLab == null ? null : labMapper.selectById(targetLab);
        List<Device> devices = targetLab == null ? List.of() : activeDevices(targetLab);
        List<Metric> metrics = activeMetrics(devices);
        if (metrics.isEmpty()) {
            return new InjectSpecVO(targetLab, lab == null ? "-" : lab.getLabName(),
                    props.getTelemetry().maxJumpRatio(),
                    props.getAlarm().gatewayOfflineSeconds(), pulseSeconds,
                    MAX_HOLD_SECONDS, List.of());
        }
        Map<Long, Device> deviceById = devices.stream()
                .collect(Collectors.toMap(Device::getId, Function.identity()));

        List<Rule> rules = ruleMapper.selectList(new LambdaQueryWrapper<Rule>()
                .in(Rule::getMetricId, metrics.stream().map(Metric::getId).toList())
                .eq(Rule::getEnabled, 1));
        Map<Long, List<Rule>> ruleByMetric = rules.stream()
                .collect(Collectors.groupingBy(Rule::getMetricId));

        Map<Long, Integer> openLevels = openLevelByMetric(targetLab);
        Map<Long, Hold> labHolds = holds.getOrDefault(targetLab, Map.of());

        List<MetricSpecVO> list = new ArrayList<>(metrics.size());
        for (Metric m : metrics) {
            Device d = deviceById.get(m.getDevId());
            LatestValueStore.Latest latest = latestValueStore.get(m.getId());
            Hold hold = labHolds.get(m.getId());
            double min = m.getRangeMin() == null ? 0 : m.getRangeMin().doubleValue();
            double max = m.getRangeMax() == null ? 100 : m.getRangeMax().doubleValue();
            String devType = d == null ? "" : d.getDevType();
            list.add(new MetricSpecVO(
                    m.getId(), m.getMetricCode(), m.getName(), m.getUnit(),
                    d == null ? "-" : d.getDevCode(), devType,
                    d == null ? "" : d.getInstallPos(),
                    min, max, stepOf(max - min),
                    "DOOR".equals(devType) || "门磁".equals(m.getName()),
                    latest == null ? null : latest.value(),
                    latest == null ? 1 : latest.quality(),
                    latest == null ? null : latest.ts(),
                    openLevels.getOrDefault(m.getId(), 0),
                    parseThresholds(ruleByMetric.getOrDefault(m.getId(), List.of())),
                    hold == null || !hold.alive() ? 0 : hold.secondsLeft()));
        }
        // 设备编号天然有序（TH-01 / SM-01 / GS-01 / DR-01），面板按这个顺序排就不用前端再排
        list.sort(Comparator.comparing(MetricSpecVO::metricCode));
        return new InjectSpecVO(targetLab, lab == null ? "-" : lab.getLabName(),
                props.getTelemetry().maxJumpRatio(),
                props.getAlarm().gatewayOfflineSeconds(), pulseSeconds,
                MAX_HOLD_SECONDS, list);
    }

    /** 解析一个测点的分级阈值：取表达式里第一个非 duration 的比较 */
    private List<MetricSpecVO.Threshold> parseThresholds(List<Rule> rules) {
        List<MetricSpecVO.Threshold> out = new ArrayList<>(rules.size());
        for (Rule r : rules) {
            String expr = r.getExpression();
            if (expr == null || expr.isBlank()) {
                continue;
            }
            Matcher m = CMP.matcher(expr);
            while (m.find()) {
                if ("duration".equals(m.group(1))) {
                    continue;
                }
                out.add(new MetricSpecVO.Threshold(r.getId(), r.getAlarmLevel(),
                        levelLabel(r.getAlarmLevel()), expr, m.group(2),
                        Double.parseDouble(m.group(3)), requiredSeconds(r)));
                break;
            }
        }
        out.sort(Comparator.comparingInt(MetricSpecVO.Threshold::level));
        return out;
    }

    /** 规则要求的连续满足秒数：表达式里写了就用表达式的，否则用表里的 duration_sec */
    private int requiredSeconds(Rule r) {
        String expr = r.getExpression() == null ? "" : r.getExpression();
        Matcher m = DURATION.matcher(expr);
        if (m.find()) {
            return Integer.parseInt(m.group(1));
        }
        return r.getDurationSec() == null ? 0 : r.getDurationSec();
    }

    private static String levelLabel(Integer level) {
        if (level == null) {
            return "-";
        }
        return switch (level) {
            case 1 -> "一级";
            case 2 -> "二级";
            case 3 -> "三级";
            default -> level + " 级";
        };
    }

    /** 滑块步长：跨度越小步长越细，烟雾 0—5 用 0.05 才能滑到 1.5 附近 */
    private static double stepOf(double span) {
        if (span <= 2) {
            return 0.01;
        }
        if (span <= 10) {
            return 0.05;
        }
        if (span <= 120) {
            return 0.5;
        }
        return 1;
    }

    /** 每个测点当前未关闭告警的最高等级（1 最严重），供面板直接显示「当前一级」 */
    private Map<Long, Integer> openLevelByMetric(Long labId) {
        List<Alarm> list = alarmMapper.selectList(new LambdaQueryWrapper<Alarm>()
                .eq(Alarm::getLabId, labId)
                .ne(Alarm::getStatus, 2));
        Map<Long, Integer> out = new HashMap<>();
        for (Alarm a : list) {
            if (a.getMetricId() == null || a.getMetricId() <= 0) {
                continue;
            }
            out.merge(a.getMetricId(), a.getAlarmLevel() == null ? 3 : a.getAlarmLevel(), Math::min);
        }
        return out;
    }

    /* ==================== 三、内部工具 ==================== */

    /** 组一批采样：保持值 &gt; 显式注入值 &gt; 场景值/正常基线 */
    private List<TelemetryBatch.MetricSample> buildSamples(Long labId, List<Device> devices,
                                                           List<Metric> metrics, String scene,
                                                           Map<Long, Double> overrides,
                                                           Map<Long, Integer> quality,
                                                           boolean applyHold) {
        Map<Long, Device> deviceById = devices.stream()
                .collect(Collectors.toMap(Device::getId, Function.identity()));
        Map<Long, Hold> labHolds = applyHold ? holds.getOrDefault(labId, Map.of()) : Map.of();
        List<TelemetryBatch.MetricSample> samples = new ArrayList<>(metrics.size());
        for (Metric metric : metrics) {
            Device device = deviceById.get(metric.getDevId());
            if (device == null) {
                continue;
            }
            String suffix = suffixOf(metric);
            double val;
            int q = 0;
            Hold hold = labHolds.get(metric.getId());
            if (hold != null && hold.alive()) {
                val = hold.value();
                q = hold.quality();
            } else {
                Double override = overrides == null ? null : overrides.get(metric.getId());
                val = override != null ? override : value(suffix, scene);
                Integer qo = quality == null ? null : quality.get(metric.getId());
                q = qo == null ? 0 : qo;
            }
            samples.add(new TelemetryBatch.MetricSample(device.getDevCode(), suffix, val, q));
        }
        return samples;
    }

    /** 统一出口：刷心跳 + 组报文 + 走真实接入链路 */
    private IngestResult dispatch(List<Device> devices, List<TelemetryBatch.MetricSample> samples) {
        if (samples.isEmpty()) {
            return new IngestResult(0, 0, 0, "没有可用测点");
        }
        Gateway gateway = gatewayMapper.selectById(devices.get(0).getGwId());
        if (gateway == null) {
            return new IngestResult(0, 0, 0, "设备未绑定网关");
        }
        // 先刷新网关心跳，否则演示过程中会被离线巡检误判
        shadowService.refresh(gateway.getGwSn());
        TelemetryBatch batch = new TelemetryBatch(gateway.getGwSn(), Instant.now().getEpochSecond(),
                SEQ.incrementAndGet(), samples);
        return telemetryService.ingest(batch);
    }

    private List<Device> activeDevices(Long labId) {
        List<Device> devices = deviceMapper.selectList(new LambdaQueryWrapper<Device>()
                .eq(Device::getLabId, labId).eq(Device::getStatus, 1)
                .orderByAsc(Device::getDevCode));
        return devices == null ? List.of() : devices;
    }

    private List<Metric> activeMetrics(List<Device> devices) {
        if (devices.isEmpty()) {
            return List.of();
        }
        List<Metric> metrics = metricMapper.selectList(new LambdaQueryWrapper<Metric>()
                .in(Metric::getDevId, devices.stream().map(Device::getId).toList())
                .eq(Metric::getStatus, 1).orderByAsc(Metric::getMetricCode));
        return metrics == null ? List.of() : metrics;
    }

    /** 测点编码末尾的物理量后缀：TH-01-temp → temp */
    private static String suffixOf(Metric metric) {
        String code = metric.getMetricCode() == null ? "" : metric.getMetricCode();
        return code.substring(code.lastIndexOf('-') + 1);
    }

    private void putHold(Long labId, Long metricId, double value, int quality, int holdSeconds) {
        Map<Long, Hold> h = holds.computeIfAbsent(labId, k -> new ConcurrentHashMap<>());
        int sec = Math.min(Math.max(holdSeconds, 1), MAX_HOLD_SECONDS);
        h.put(metricId, new Hold(value, quality, System.currentTimeMillis() + sec * 1000L));
    }

    /** 保持中的测点快照，供接口回执使用 */
    public List<Long> heldMetricIds(Long labId) {
        Map<Long, Hold> h = holds.get(labId);
        if (h == null) {
            return List.of();
        }
        return h.entrySet().stream()
                .filter(e -> e.getValue().alive())
                .map(Map.Entry::getKey)
                .sorted()
                .toList();
    }

    /** 所有挂了网关的实验室，供自动轮询注入使用 */
    public List<Long> labsWithGateway() {
        return gatewayMapper.selectList(null).stream()
                .map(Gateway::getLabId).filter(Objects::nonNull).distinct().toList();
    }

    /** 正常基线值（带 ±1 的自然抖动，曲线才不像一条直线） */
    private double baseline(String suffix) {
        return value(suffix, "normal");
    }

    /** 取第一个有网关的实验室，避免演示时必须先记住 ID */
    public Long firstLabId() {
        return labsWithGateway().stream().findFirst().orElse(null);
    }

    /**
     * 按场景给出测点数值。
     *
     * <p>正常值贴近真实环境（温度 24 ℃、湿度 45 %、烟雾 0.35 %obs/m、气体 5 %LEL），
     * 曲线看起来像真实现场；越限值直接踩到 SRS 表 3-3 的阈值之上。</p>
     *
     * <p>烟雾的单位是 {@code %obs/m}（每米遮光率），与 GB 4715-2024 的 dB/m 换算关系为
     * {@code dB/m = -10·log10(1 - %obs/m/100)}：本类给出的 0.35 ≈ 0.015 dB/m 属清洁空气本底，
     * 越限值 2.4 ≈ 0.105 dB/m 已进入光电感烟探测器的响应区间（0.05—0.3 dB/m），
     * 与规则 {@code smoke > 1.5}（≈0.066 dB/m）配套使用，量级与真实感烟报警一致。</p>
     */
    private double value(String suffix, String scene) {
        double jitter = (Math.random() - 0.5) * 2; // ±1 的自然波动
        return switch (suffix) {
            case "temp" -> "temp".equals(scene) ? 65.0 : 24.0 + jitter;
            case "humi" -> "humi".equals(scene) ? 85.0 : 45.0 + jitter * 2;
            case "smoke" -> "smoke".equals(scene) ? 2.4 : Math.max(0.05, 0.35 + jitter * 0.05);
            case "gas" -> "gas".equals(scene) ? 40.0 : Math.max(0, 5.0 + jitter);
            case "door" -> "door".equals(scene) ? 1.0 : 0.0;
            /*
             * ===== 以下五个后缀服务于 A303/A304/A305 的专业测点 =====
             *
             * 为什么必须在这里登记：suffixOf() 按测点编码末段取值，未登记的物理量会落到
             * default → 0.0。后果不只是"数不好看"：0.0 会让漏液/粉尘这类"有值即为异常"或
             * "低于下限即异常"的规则出现**常驻误报或永久静默**，风险分的"数据中断"项也会
             * 因为值不变化被误判。所以新后缀与量程、规则阈值必须成套出现。
             */
            // 氯气/VOC：室内清洁本底 0.02 ppm 上下浮动，远低于 0.5 / 20 ppm 的一级阈值
            case "toxic" -> Math.max(0, 0.02 + jitter * 0.01);
            // 漏液：无水为 0，检测到水/电解液为 1（0/1 开关量，不做抖动）
            case "leak" -> 0.0;
            // 粉尘：制样台附近的洁净室内本底 35 μg/m³（GB/T 18883 可吸入颗粒物限值 150）
            case "dust" -> Math.max(0, 35.0 + jitter * 6);
            // 排风风速：柜面/支管风速 0.85 m/s，落在 GB 50019 要求的 0.5—1.0 区间内
            case "wind" -> Math.max(0.1, 0.85 + jitter * 0.08);
            // 炉膛温度：未开炉时与室温同温，开炉后才会进到 600—900 的红热区间
            case "oven" -> Math.max(0, 24.0 + jitter * 0.8);
            default -> 0.0;
        };
    }

    /**
     * 一条保持记录。
     *
     * @param value           保持的采样值
     * @param quality         质量位：0 正常 / 1 可疑
     * @param expireAtMillis  到期时间戳（毫秒）
     */
    public record Hold(double value, int quality, long expireAtMillis) {

        public boolean alive() {
            return System.currentTimeMillis() < expireAtMillis;
        }

        public int secondsLeft() {
            long left = (expireAtMillis - System.currentTimeMillis()) / 1000;
            return left <= 0 ? 0 : (int) left;
        }
    }
}
