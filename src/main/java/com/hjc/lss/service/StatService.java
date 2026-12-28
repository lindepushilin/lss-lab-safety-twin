package com.hjc.lss.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.hjc.lss.domain.entity.Alarm;
import com.hjc.lss.domain.entity.AlarmHandle;
import com.hjc.lss.domain.entity.Lab;
import com.hjc.lss.domain.enums.AlarmLevel;
import com.hjc.lss.domain.enums.AlarmStatus;
import com.hjc.lss.domain.vo.AlarmSummaryVO;
import com.hjc.lss.mapper.AlarmHandleMapper;
import com.hjc.lss.mapper.AlarmMapper;
import com.hjc.lss.mapper.LabMapper;
import com.hjc.lss.security.DataScopeGuard;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;

/**
 * 告警统计分析（FR-M05-001）。
 *
 * <p>统计的四个维度对应 SRS 的验收口径：总数、待确认数、按等级分布、按实验室分布
 * （含平均处置时长）。平均处置时长只统计“已关闭”告警，取 t_alarm_handle 里
 * 处置动作写入的 duration_sec（从告警产生到关闭的秒数）。</p>
 *
 * <p>实现说明：当前按“取明细后在内存聚合”实现，数据量在演示规模（万级以内）足够；
 * 生产若达百万级，把本类方法改为 {@code AlarmMapper} 里的 {@code GROUP BY} 聚合 SQL 即可，
 * 对外签名不变。</p>
 */
@Service
public class StatService {

    private final AlarmMapper alarmMapper;
    private final AlarmHandleMapper alarmHandleMapper;
    private final LabMapper labMapper;
    private final DataScopeGuard dataScopeGuard;

    public StatService(AlarmMapper alarmMapper, AlarmHandleMapper alarmHandleMapper,
                       LabMapper labMapper, DataScopeGuard dataScopeGuard) {
        this.alarmMapper = alarmMapper;
        this.alarmHandleMapper = alarmHandleMapper;
        this.labMapper = labMapper;
        this.dataScopeGuard = dataScopeGuard;
    }

    /**
     * 告警统计。
     *
     * @param labId 实验室；为空表示当前用户可见的全部实验室
     * @param from  起始时间（含）
     * @param to    结束时间（不含）
     */
    public AlarmSummaryVO alarmSummary(Long labId, LocalDateTime from, LocalDateTime to) {
        List<Long> visible = dataScopeGuard.visibleLabs();
        if (labId != null) {
            dataScopeGuard.assertLab(labId);
        }
        List<Alarm> alarms = alarmMapper.selectList(new LambdaQueryWrapper<Alarm>()
                .eq(labId != null, Alarm::getLabId, labId)
                .in(visible != null, Alarm::getLabId, visible)
                .ge(Alarm::getAlarmTime, from)
                .lt(Alarm::getAlarmTime, to));
        if (alarms.isEmpty()) {
            return new AlarmSummaryVO(0, 0, 0, 0, levelMap(List.of()), List.of(), 0);
        }

        long pending = alarms.stream().filter(a -> a.getStatus() == AlarmStatus.PENDING.getCode()).count();
        long handling = alarms.stream().filter(a -> a.getStatus() == AlarmStatus.HANDLING.getCode()).count();
        long closed = alarms.stream().filter(a -> a.getStatus() == AlarmStatus.CLOSED.getCode()).count();

        // 实验室名称一次查全，避免逐行查库
        Map<Long, String> labNames = labMapper.selectList(null).stream()
                .collect(Collectors.toMap(Lab::getId, Lab::getLabName));

        // 已关闭告警的处置时长：一条告警只取最后一次处置记录
        List<Long> closedIds = alarms.stream()
                .filter(a -> a.getStatus() == AlarmStatus.CLOSED.getCode())
                .map(Alarm::getId).toList();
        Map<Long, Integer> durationByAlarm = new LinkedHashMap<>();
        if (!closedIds.isEmpty()) {
            alarmHandleMapper.selectList(new LambdaQueryWrapper<AlarmHandle>()
                            .in(AlarmHandle::getAlarmId, closedIds)
                            .orderByAsc(AlarmHandle::getHandleTime))
                    .forEach(h -> durationByAlarm.put(h.getAlarmId(),
                            h.getDurationSec() == null ? 0 : h.getDurationSec()));
        }

        // 按实验室聚合
        Map<Long, List<Alarm>> byLab = alarms.stream()
                .collect(Collectors.groupingBy(a -> a.getLabId() == null ? -1L : a.getLabId(),
                        LinkedHashMap::new, Collectors.toList()));
        List<AlarmSummaryVO.LabStat> labStats = new ArrayList<>(byLab.size());
        byLab.forEach((id, list) -> {
            List<Integer> durations = list.stream()
                    .map(a -> durationByAlarm.get(a.getId()))
                    .filter(d -> d != null && d > 0).toList();
            long avg = durations.isEmpty() ? 0
                    : Math.round(durations.stream().mapToInt(Integer::intValue).average().orElse(0));
            labStats.add(new AlarmSummaryVO.LabStat(id, labNames.getOrDefault(id, "未知实验室"),
                    list.size(), avg));
        });
        labStats.sort((a, b) -> Long.compare(b.count(), a.count()));

        long avgAll = Math.round(durationByAlarm.values().stream().filter(d -> d > 0)
                .mapToLong(Integer::longValue).average().orElse(0d));

        return new AlarmSummaryVO(alarms.size(), pending, handling, closed,
                levelMap(alarms), labStats, avgAll);
    }

    /** 按等级统计，键用中文标签，前端直接渲染图例 */
    private Map<String, Long> levelMap(List<Alarm> alarms) {
        Map<Integer, Long> raw = alarms.stream()
                .filter(a -> a.getAlarmLevel() != null)
                .collect(Collectors.groupingBy(Alarm::getAlarmLevel, Collectors.counting()));
        Map<String, Long> result = new LinkedHashMap<>();
        for (AlarmLevel level : AlarmLevel.values()) {
            result.put(level.getLabel(), raw.getOrDefault(level.getCode(), 0L));
        }
        return result;
    }

    /** 供报表服务复用的实验室名称解析 */
    Map<Long, String> labNameMap() {
        return labMapper.selectList(null).stream()
                .collect(Collectors.toMap(Lab::getId, Lab::getLabName, (a, b) -> a));
    }

    /** 供报表服务复用：按条件取告警明细（按时间倒序） */
    List<Alarm> listAlarms(Long labId, LocalDateTime from, LocalDateTime to) {
        if (labId != null) {
            dataScopeGuard.assertLab(labId);
        }
        List<Long> visible = dataScopeGuard.visibleLabs();
        return alarmMapper.selectList(new LambdaQueryWrapper<Alarm>()
                .eq(labId != null, Alarm::getLabId, labId)
                .in(visible != null, Alarm::getLabId, visible)
                .ge(Alarm::getAlarmTime, from)
                .lt(Alarm::getAlarmTime, to)
                .orderByDesc(Alarm::getAlarmTime));
    }
}
