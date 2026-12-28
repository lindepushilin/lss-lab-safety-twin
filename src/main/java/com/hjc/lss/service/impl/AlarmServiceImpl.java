package com.hjc.lss.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.hjc.lss.common.api.ErrorCode;
import com.hjc.lss.common.api.PageResult;
import com.hjc.lss.common.exception.BizException;
import com.hjc.lss.config.LssProperties;
import com.hjc.lss.domain.dto.AlarmDraft;
import com.hjc.lss.domain.entity.Alarm;
import com.hjc.lss.domain.entity.Device;
import com.hjc.lss.domain.entity.Gateway;
import com.hjc.lss.domain.entity.Lab;
import com.hjc.lss.domain.entity.Metric;
import com.hjc.lss.domain.enums.AlarmLevel;
import com.hjc.lss.domain.enums.AlarmStatus;
import com.hjc.lss.domain.enums.HandleResult;
import com.hjc.lss.domain.vo.AlarmVO;
import com.hjc.lss.mapper.AlarmHandleMapper;
import com.hjc.lss.mapper.AlarmMapper;
import com.hjc.lss.mapper.DeviceMapper;
import com.hjc.lss.mapper.LabMapper;
import com.hjc.lss.mapper.MetricMapper;
import com.hjc.lss.security.DataScopeGuard;
import com.hjc.lss.service.AlarmService;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 告警服务实现（SRS 5.3 {@code AlarmServiceImpl}）。
 *
 * <p>本类是整个告警链路的中枢，三件事必须严丝合缝：
 * <ol>
 *   <li><b>编号生成</b>：{@code AL20261214-0001}，按天重置，用“库内当日条数 + 内存计数器”保证唯一；</li>
 *   <li><b>去抖合并</b>：同测点同等级 5 分钟内只生成一条，后续命中累加次数（BR-005）；</li>
 *   <li><b>异步通知</b>：落库后立即交给通知线程池，不阻塞遥测链路。</li>
 * </ol></p>
 */
@Service
public class AlarmServiceImpl implements AlarmService {

    private static final Logger log = LoggerFactory.getLogger(AlarmServiceImpl.class);
    private static final DateTimeFormatter NO_DATE = DateTimeFormatter.ofPattern("yyyyMMdd");

    private final AlarmMapper alarmMapper;
    private final AlarmHandleMapper handleMapper;
    private final MetricMapper metricMapper;
    private final DeviceMapper deviceMapper;
    private final LabMapper labMapper;
    private final DataScopeGuard dataScopeGuard;
    private final AlarmNotifier notifier;
    private final LssProperties props;

    /** 当日告警序号 */
    private final AtomicInteger dailySeq = new AtomicInteger(0);
    private String seqDate = "";

    public AlarmServiceImpl(AlarmMapper alarmMapper, AlarmHandleMapper handleMapper, MetricMapper metricMapper,
                            DeviceMapper deviceMapper, LabMapper labMapper, DataScopeGuard dataScopeGuard,
                            AlarmNotifier notifier, LssProperties props) {
        this.alarmMapper = alarmMapper;
        this.handleMapper = handleMapper;
        this.metricMapper = metricMapper;
        this.deviceMapper = deviceMapper;
        this.labMapper = labMapper;
        this.dataScopeGuard = dataScopeGuard;
        this.notifier = notifier;
        this.props = props;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Alarm raise(AlarmDraft draft) {
        LocalDateTime now = LocalDateTime.now();
        LocalDateTime windowStart = now.minusSeconds(props.getAlarm().mergeWindowSeconds());

        // 去抖合并：查同测点、同等级、未关闭且最近 5 分钟内命中过的告警
        Alarm existing = alarmMapper.selectOne(new LambdaQueryWrapper<Alarm>()
                .eq(Alarm::getMetricId, draft.metricId())
                .eq(Alarm::getAlarmLevel, draft.level())
                .ne(Alarm::getStatus, AlarmStatus.CLOSED.getCode())
                .ge(Alarm::getLastHitTime, windowStart)
                .orderByDesc(Alarm::getLastHitTime)
                .last("LIMIT 1"));
        if (existing != null) {
            existing.setRepeatCount(existing.getRepeatCount() + 1);
            existing.setLastHitTime(now);
            existing.setTriggerValue(draft.value());
            alarmMapper.updateById(existing);
            log.debug("告警 {} 合并第 {} 次（测点 {}）", existing.getAlarmNo(),
                    existing.getRepeatCount(), draft.metricId());
            return existing;
        }

        Alarm alarm = new Alarm();
        alarm.setAlarmNo(nextAlarmNo());
        alarm.setMetricId(draft.metricId());
        alarm.setLabId(draft.labId());
        alarm.setRuleId(draft.ruleId());
        alarm.setAlarmType("METRIC");
        alarm.setAlarmLevel(draft.level());
        alarm.setTriggerValue(draft.value());
        alarm.setThresholdValue(draft.threshold());
        alarm.setAlarmTime(now);
        alarm.setStatus(AlarmStatus.PENDING.getCode());
        alarm.setRepeatCount(1);
        alarm.setLastHitTime(now);
        alarmMapper.insert(alarm);

        // 落库后立刻异步通知，保证“告警生成 ≤ 1 s”指标
        notifier.notifyAsync(alarm.getId());
        log.info("生成{}告警 {} 测点 {} 实测 {}", AlarmLevel.of(draft.level()).getLabel(),
                alarm.getAlarmNo(), draft.metricId(), draft.value());
        return alarm;
    }

    @Override
    public Alarm raiseGatewayOffline(Gateway gateway) {
        // 同实验室已有未关闭的离线告警则不重复生成
        Alarm existing = alarmMapper.selectOne(new LambdaQueryWrapper<Alarm>()
                .eq(Alarm::getLabId, gateway.getLabId())
                .eq(Alarm::getAlarmType, "GATEWAY_OFFLINE")
                .ne(Alarm::getStatus, AlarmStatus.CLOSED.getCode())
                .last("LIMIT 1"));
        if (existing != null) {
            return existing;
        }
        LocalDateTime now = LocalDateTime.now();
        Alarm alarm = new Alarm();
        alarm.setAlarmNo(nextAlarmNo());
        alarm.setMetricId(0L);
        alarm.setLabId(gateway.getLabId());
        alarm.setAlarmType("GATEWAY_OFFLINE");
        alarm.setAlarmLevel(AlarmLevel.L3.getCode());
        alarm.setTriggerValue(java.math.BigDecimal.ZERO);
        alarm.setAlarmTime(now);
        alarm.setStatus(AlarmStatus.PENDING.getCode());
        alarm.setRepeatCount(1);
        alarm.setLastHitTime(now);
        alarmMapper.insert(alarm);
        notifier.notifyAsync(alarm.getId());
        log.warn("网关 {} 离线，已生成告警 {}", gateway.getGwSn(), alarm.getAlarmNo());
        return alarm;
    }

    @Override
    public PageResult<AlarmVO> page(int pageNo, int pageSize, Long labId, Integer level, Integer status) {
        // 显式指定实验室时必须先过数据权限，否则巡检员改个 URL 参数就能看别室告警
        if (labId != null) {
            dataScopeGuard.assertLab(labId);
        }
        List<Long> visible = dataScopeGuard.visibleLabs();
        LambdaQueryWrapper<Alarm> wrapper = new LambdaQueryWrapper<Alarm>()
                .eq(labId != null, Alarm::getLabId, labId)
                .in(visible != null, Alarm::getLabId, visible)
                .eq(level != null, Alarm::getAlarmLevel, level)
                .eq(status != null, Alarm::getStatus, status)
                .orderByDesc(Alarm::getAlarmTime);
        Page<Alarm> page = alarmMapper.selectPage(new Page<>(pageNo, pageSize), wrapper);
        List<AlarmVO> rows = toVoList(page.getRecords());
        return new PageResult<>(page.getTotal(), page.getCurrent(), page.getSize(), rows);
    }

    @Override
    public AlarmVO detail(Long alarmId) {
        Alarm alarm = alarmMapper.selectById(alarmId);
        if (alarm == null) {
            throw new BizException(ErrorCode.ALARM_NOT_FOUND);
        }
        dataScopeGuard.assertLab(alarm.getLabId());
        return toVoList(List.of(alarm)).get(0);
    }

    @Override
    public int escalateTimeout(int timeoutMinutes) {
        LocalDateTime deadline = LocalDateTime.now().minusMinutes(timeoutMinutes);
        List<Alarm> timeout = alarmMapper.selectList(new LambdaQueryWrapper<Alarm>()
                .eq(Alarm::getStatus, AlarmStatus.PENDING.getCode())
                .le(Alarm::getAlarmTime, deadline));
        for (Alarm alarm : timeout) {
            if (AlarmLevel.of(alarm.getAlarmLevel()) == AlarmLevel.L1) {
                continue; // 已是一级，无需再升级
            }
            Alarm update = new Alarm();
            update.setId(alarm.getId());
            update.setAlarmLevel(AlarmLevel.L1.getCode());
            alarmMapper.updateById(update);
            notifier.notifyAsync(alarm.getId());
            log.warn("告警 {} 超过 {} 分钟未确认，已升级为一级", alarm.getAlarmNo(), timeoutMinutes);
        }
        return timeout.size();
    }

    @Override
    public long countOpen(Long labId) {
        return alarmMapper.selectCount(new LambdaQueryWrapper<Alarm>()
                .eq(labId != null, Alarm::getLabId, labId)
                .ne(Alarm::getStatus, AlarmStatus.CLOSED.getCode()));
    }

    @Override
    public Map<Long, Integer> openLevelByMetric(Long labId) {
        List<Alarm> open = alarmMapper.selectList(new LambdaQueryWrapper<Alarm>()
                .eq(labId != null, Alarm::getLabId, labId)
                .ne(Alarm::getStatus, AlarmStatus.CLOSED.getCode())
                .gt(Alarm::getMetricId, 0));
        Map<Long, Integer> result = new HashMap<>();
        for (Alarm alarm : open) {
            // 同一测点可能同时存在一级与二级，取最高等级（数字最小）
            result.merge(alarm.getMetricId(), alarm.getAlarmLevel(), Math::min);
        }
        return result;
    }

    // ------------------------------------------------------------------ 内部方法

    /** 生成告警编号：AL + 日期 + 4 位序号，跨天自动重置 */
    private synchronized String nextAlarmNo() {
        String today = LocalDate.now().format(NO_DATE);
        if (!today.equals(seqDate)) {
            long count = alarmMapper.selectCount(new LambdaQueryWrapper<Alarm>()
                    .likeRight(Alarm::getAlarmNo, "AL" + today));
            dailySeq.set((int) count);
            seqDate = today;
        }
        return "AL" + today + "-" + String.format("%04d", dailySeq.incrementAndGet());
    }

    /** 批量装配 VO：一次查出测点、设备、实验室，避免逐行查询 */
    private List<AlarmVO> toVoList(List<Alarm> alarms) {
        if (alarms.isEmpty()) {
            return List.of();
        }
        List<Long> metricIds = alarms.stream().map(Alarm::getMetricId).filter(id -> id > 0).distinct().toList();
        Map<Long, Metric> metrics = metricIds.isEmpty() ? Map.of()
                : metricMapper.selectBatchIds(metricIds).stream()
                .collect(Collectors.toMap(Metric::getId, Function.identity()));
        Map<Long, Device> devices = metrics.isEmpty() ? Map.of()
                : deviceMapper.selectBatchIds(metrics.values().stream().map(Metric::getDevId).distinct().toList())
                .stream().collect(Collectors.toMap(Device::getId, Function.identity()));
        Map<Long, Lab> labs = labMapper.selectList(null).stream()
                .collect(Collectors.toMap(Lab::getId, Function.identity()));
        Map<Long, com.hjc.lss.domain.entity.AlarmHandle> handles = handleMapper.selectList(
                        new LambdaQueryWrapper<com.hjc.lss.domain.entity.AlarmHandle>()
                                .in(com.hjc.lss.domain.entity.AlarmHandle::getAlarmId,
                                        alarms.stream().map(Alarm::getId).toList()))
                .stream().collect(Collectors.toMap(com.hjc.lss.domain.entity.AlarmHandle::getAlarmId,
                        Function.identity(), (a, b) -> a));

        return alarms.stream().map(alarm -> {
            Metric metric = metrics.get(alarm.getMetricId());
            Device device = metric == null ? null : devices.get(metric.getDevId());
            Lab lab = labs.get(alarm.getLabId());
            AlarmLevel level = AlarmLevel.of(alarm.getAlarmLevel());
            com.hjc.lss.domain.entity.AlarmHandle handle = handles.get(alarm.getId());
            String handleLabel = null;
            try {
                handleLabel = handle == null ? null : HandleResult.of(handle.getHandleResult()).getLabel();
            } catch (IllegalArgumentException ignored) {
                handleLabel = "-";
            }
            return new AlarmVO(alarm.getId(), alarm.getAlarmNo(), alarm.getLabId(),
                    lab == null ? "-" : lab.getLabName(), alarm.getMetricId(),
                    metric == null ? "网关离线" : metric.getName(),
                    device == null ? "-" : device.getDevCode(),
                    metric == null ? "" : metric.getUnit(),
                    alarm.getAlarmLevel(), level.getLabel(), level.getColor(),
                    alarm.getTriggerValue(), alarm.getThresholdValue(), alarm.getAlarmTime(),
                    alarm.getLastHitTime(),
                    alarm.getStatus(), AlarmStatus.of(alarm.getStatus()).getLabel(),
                    alarm.getRepeatCount(), alarm.getNotifyResult(), handleLabel,
                    handle == null ? null : handle.getDurationSec());
        }).toList();
    }
}
