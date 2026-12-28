package com.hjc.lss.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.hjc.lss.domain.entity.Alarm;
import com.hjc.lss.domain.entity.Device;
import com.hjc.lss.domain.entity.Lab;
import com.hjc.lss.domain.entity.Metric;
import com.hjc.lss.domain.enums.AlarmStatus;
import com.hjc.lss.domain.vo.LabRiskVO;
import com.hjc.lss.infrastructure.telemetry.LatestValueStore;
import com.hjc.lss.mapper.AlarmMapper;
import com.hjc.lss.mapper.DeviceMapper;
import com.hjc.lss.mapper.LabMapper;
import com.hjc.lss.mapper.MetricMapper;
import com.hjc.lss.security.DataScopeGuard;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;

/**
 * 实验室风险动态评估（看板“实验室风险概览”）。
 *
 * <p><b>为什么要做这件事：</b>{@code t_lab.risk_level} 是建账时登记的固有风险，
 * 一旦录入就不再变化，无法回答“现在哪间实验室最危险”。本服务在每次请求时用
 * <b>实时数据</b>重算一个 0—100 的动态风险分，让看板能随现场状态变化。</p>
 *
 * <p><b>评分口径（可解释，答辩可直接讲）：</b></p>
 * <pre>
 *   风险分 = 固有底分 + 告警分 + 质量分 + 通信分      （上限 100）
 *
 *   固有底分：风险等级 1/2/3 →  8 / 16 / 24        （占 24 分，代表工艺与场地的先天风险）
 *   告警分  ：一级 ×26 + 二级 ×13 + 三级 ×5，封顶 52 （占 52 分，实时风险的主要来源）
 *   质量分  ：可疑测点 ×3，封顶 12                  （数据不可信本身就是风险）
 *   通信分  ：断线测点 ×2.5，封顶 12                （看不见的现场比看见的更危险）
 * </pre>
 *
 * <p><b>判定阈值：</b>≥70 极高（红）、50—69 高（橙）、28—49 中（蓝）、&lt;28 低（绿）。
 * 权重集中放在 {@link #ALARM_WEIGHT} 等常量里，调整口径只需要改这一处。</p>
 *
 * <p><b>未布点的实验室</b>不参与"高分"判定：没有数据时既不能说它安全，也不该凭空判它危险，
 * 因此分数打对折并标记为“待布点”，由管理员补充测点后再评估。</p>
 */
@Service
public class LabRiskService {

    /** 数据超过该秒数未更新视为中断，与孪生大屏的口径保持一致 */
    private static final long STALE_SECONDS = 90;

    /** 固有风险等级对应底分（索引 0 占位，1/2/3 级依次 8/16/24） */
    private static final int[] STATIC_BASE = {0, 8, 16, 24};

    /** 单条未关闭告警的加权（按等级） */
    private static final int[] ALARM_WEIGHT = {0, 26, 13, 5};

    private static final int ALARM_CAP = 52;
    private static final double SUSPECT_WEIGHT = 3;
    private static final int SUSPECT_CAP = 12;
    private static final double STALE_WEIGHT = 2.5;
    private static final int STALE_CAP = 12;

    private final LabMapper labMapper;
    private final DeviceMapper deviceMapper;
    private final MetricMapper metricMapper;
    private final AlarmMapper alarmMapper;
    private final LatestValueStore latestValueStore;
    private final DataScopeGuard dataScopeGuard;

    public LabRiskService(LabMapper labMapper, DeviceMapper deviceMapper, MetricMapper metricMapper,
                          AlarmMapper alarmMapper, LatestValueStore latestValueStore,
                          DataScopeGuard dataScopeGuard) {
        this.labMapper = labMapper;
        this.deviceMapper = deviceMapper;
        this.metricMapper = metricMapper;
        this.alarmMapper = alarmMapper;
        this.latestValueStore = latestValueStore;
        this.dataScopeGuard = dataScopeGuard;
    }

    /**
     * 当前用户可见的全部实验室的风险画像，按风险分从高到低排序。
     *
     * <p>实现上只用 4 条查询（实验室、设备、测点、未关闭告警）后在内存聚合，
     * 不做逐实验室循环查库，避免 5 间实验室就产生 20 次查询。</p>
     */
    public List<LabRiskVO> summary() {
        List<Long> visible = dataScopeGuard.visibleLabs();
        List<Lab> labs = labMapper.selectList(new LambdaQueryWrapper<Lab>()
                .eq(Lab::getStatus, 1)
                .in(visible != null, Lab::getId, visible)
                .orderByAsc(Lab::getId));
        if (labs.isEmpty()) {
            return List.of();
        }

        List<Device> devices = deviceMapper.selectList(new LambdaQueryWrapper<Device>()
                .eq(Device::getStatus, 1)
                .in(visible != null, Device::getLabId, visible));
        Map<Long, Device> deviceById = devices.stream()
                .collect(Collectors.toMap(Device::getId, Function.identity()));

        List<Metric> metrics = deviceById.isEmpty() ? List.of()
                : metricMapper.selectList(new LambdaQueryWrapper<Metric>()
                        .eq(Metric::getStatus, 1)
                        .in(Metric::getDevId, deviceById.keySet()));
        Map<Long, List<Metric>> metricsByLab = new HashMap<>();
        for (Metric metric : metrics) {
            Device device = deviceById.get(metric.getDevId());
            if (device == null || device.getLabId() == null) {
                continue;
            }
            metricsByLab.computeIfAbsent(device.getLabId(), k -> new ArrayList<>()).add(metric);
        }

        List<Alarm> openAlarms = alarmMapper.selectList(new LambdaQueryWrapper<Alarm>()
                .ne(Alarm::getStatus, AlarmStatus.CLOSED.getCode())
                .in(visible != null, Alarm::getLabId, visible));
        Map<Long, List<Alarm>> alarmsByLab = openAlarms.stream()
                .filter(a -> a.getLabId() != null)
                .collect(Collectors.groupingBy(Alarm::getLabId));

        List<LabRiskVO> result = new ArrayList<>(labs.size());
        for (Lab lab : labs) {
            result.add(evaluate(lab,
                    metricsByLab.getOrDefault(lab.getId(), List.of()),
                    alarmsByLab.getOrDefault(lab.getId(), List.of())));
        }
        result.sort(Comparator.comparingInt(LabRiskVO::score).reversed()
                .thenComparing(LabRiskVO::labId));
        return result;
    }

    /** 单间实验室的风险评估，全部输入都来自实时数据 */
    private LabRiskVO evaluate(Lab lab, List<Metric> metrics, List<Alarm> alarms) {
        int staticLevel = lab.getRiskLevel() == null ? 2 : lab.getRiskLevel();
        int staticBase = STATIC_BASE[Math.min(3, Math.max(1, staticLevel))];

        if (metrics.isEmpty()) {
            return new LabRiskVO(lab.getId(), lab.getLabCode(), lab.getLabName(), staticLevel,
                    staticBase / 2, "待布点", "#6b7C95", 0, alarms.size(), 0, 0, 0, 0, 0,
                    "该实验室尚未布设测点，无法依据数据评估",
                    List.of("尚无测点，风险分仅保留固有底分的一半"));
        }

        int l1 = 0, l2 = 0, l3 = 0;
        for (Alarm alarm : alarms) {
            int level = alarm.getAlarmLevel() == null ? 3 : alarm.getAlarmLevel();
            if (level <= 1) {
                l1++;
            } else if (level == 2) {
                l2++;
            } else {
                l3++;
            }
        }
        int alarmRaw = l1 * ALARM_WEIGHT[1] + l2 * ALARM_WEIGHT[2] + l3 * ALARM_WEIGHT[3];
        int alarmScore = Math.min(ALARM_CAP, alarmRaw);

        int suspect = 0, stale = 0;
        LocalDateTime now = LocalDateTime.now();
        for (Metric metric : metrics) {
            LatestValueStore.Latest latest = latestValueStore.get(metric.getId());
            if (latest == null) {
                stale++;
                continue;
            }
            if (latest.quality() == 1) {
                suspect++;
            }
            if (latest.ts() == null
                    || Duration.between(latest.ts(), now).getSeconds() > STALE_SECONDS) {
                stale++;
            }
        }
        int qualityScore = (int) Math.min(SUSPECT_CAP, Math.round(suspect * SUSPECT_WEIGHT));
        int commScore = (int) Math.min(STALE_CAP, Math.round(stale * STALE_WEIGHT));

        int score = Math.min(100, staticBase + alarmScore + qualityScore + commScore);

        List<String> reasons = new ArrayList<>(4);
        if (alarmScore > 0) {
            StringBuilder sb = new StringBuilder("未关闭告警 ").append(alarms.size()).append(" 条");
            List<String> parts = new ArrayList<>();
            if (l1 > 0) {
                parts.add("一级 " + l1);
            }
            if (l2 > 0) {
                parts.add("二级 " + l2);
            }
            if (l3 > 0) {
                parts.add("三级 " + l3);
            }
            if (!parts.isEmpty()) {
                sb.append("（").append(String.join(" / ", parts)).append("）");
            }
            sb.append("，加权 ").append(alarmScore).append(" 分");
            reasons.add(sb.toString());
        }
        if (qualityScore > 0) {
            reasons.add("可疑数据 " + suspect + " 个，加权 " + qualityScore + " 分");
        }
        if (commScore > 0) {
            reasons.add("数据中断 " + stale + " 个测点，加权 " + commScore + " 分");
        }
        reasons.add("固有风险 " + staticLevel + " 级，底分 " + staticBase + " 分");

        String grade;
        String color;
        if (score >= 70) {
            grade = "极高";
            color = "#C00000";
        } else if (score >= 50) {
            grade = "高";
            color = "#ED7D31";
        } else if (score >= 28) {
            grade = "中";
            color = "#2E75B6";
        } else {
            grade = "低";
            color = "#35C07F";
        }

        String topReason = reasons.isEmpty() ? "运行平稳，无风险因子" : reasons.get(0);
        return new LabRiskVO(lab.getId(), lab.getLabCode(), lab.getLabName(), staticLevel,
                score, grade, color, metrics.size(), alarms.size(), l1, l2, l3,
                suspect, stale, topReason, reasons);
    }
}
