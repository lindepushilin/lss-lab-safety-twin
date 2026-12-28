package com.hjc.lss.service.impl;

import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.hjc.lss.common.api.ErrorCode;
import com.hjc.lss.common.exception.BizException;
import com.hjc.lss.domain.dto.AlarmHandleCmd;
import com.hjc.lss.domain.entity.Alarm;
import com.hjc.lss.domain.entity.AlarmHandle;
import com.hjc.lss.domain.entity.Metric;
import com.hjc.lss.domain.enums.AlarmLevel;
import com.hjc.lss.domain.enums.AlarmStatus;
import com.hjc.lss.domain.enums.HandleResult;
import com.hjc.lss.infrastructure.ws.AlarmWebSocketHandler;
import com.hjc.lss.mapper.AlarmHandleMapper;
import com.hjc.lss.mapper.AlarmMapper;
import com.hjc.lss.mapper.MetricMapper;
import com.hjc.lss.security.DataScopeGuard;
import com.hjc.lss.security.LoginUser;
import com.hjc.lss.security.UserContext;
import com.hjc.lss.service.AlarmHandleService;
import com.hjc.lss.service.AuditService;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 告警处置服务实现（SRS 5.3 {@code AlarmHandleServiceImpl.close}）。
 *
 * <p>逐条对应 UC-M03-006：
 * <ol>
 *   <li>确认：写 {@code confirm_by / confirm_time}，状态改为处置中；</li>
 *   <li>关闭：校验处置结果与说明长度（≥ 10 字），写处置记录并计算处置时长；</li>
 *   <li>结果为“需维修”时，生成站内维修提醒并通知管理员；</li>
 *   <li>全程不允许跨实验室操作（403 + 越权审计）。</li>
 * </ol></p>
 */
@Service
public class AlarmHandleServiceImpl implements AlarmHandleService {

    private static final Logger log = LoggerFactory.getLogger(AlarmHandleServiceImpl.class);
    /** BR-008：处置说明不少于 10 字 */
    private static final int MIN_DESC_LENGTH = 10;

    private final AlarmMapper alarmMapper;
    private final AlarmHandleMapper handleMapper;
    private final MetricMapper metricMapper;
    private final DataScopeGuard dataScopeGuard;
    private final AuditService auditService;
    private final AlarmWebSocketHandler alarmChannel;

    public AlarmHandleServiceImpl(AlarmMapper alarmMapper, AlarmHandleMapper handleMapper,
                                  MetricMapper metricMapper, DataScopeGuard dataScopeGuard,
                                  AuditService auditService, AlarmWebSocketHandler alarmChannel) {
        this.alarmMapper = alarmMapper;
        this.handleMapper = handleMapper;
        this.metricMapper = metricMapper;
        this.dataScopeGuard = dataScopeGuard;
        this.auditService = auditService;
        this.alarmChannel = alarmChannel;
    }

    @Override
    public void confirm(Long alarmId) {
        LoginUser user = UserContext.require();
        Alarm alarm = requireAlarm(alarmId);
        dataScopeGuard.assertLab(alarm.getLabId());

        AlarmStatus status = AlarmStatus.of(alarm.getStatus());
        if (status != AlarmStatus.PENDING) {
            throw new BizException(ErrorCode.ALARM_STATUS_ILLEGAL,
                    "当前状态为「" + status.getLabel() + "」，不能再次确认");
        }
        // 乐观锁：只有仍处于“待确认”才能改成“处置中”，并发时后到者更新 0 行
        int rows = alarmMapper.update(null, new LambdaUpdateWrapper<Alarm>()
                .eq(Alarm::getId, alarmId)
                .eq(Alarm::getStatus, AlarmStatus.PENDING.getCode())
                .set(Alarm::getStatus, AlarmStatus.HANDLING.getCode())
                .set(Alarm::getConfirmBy, user.userId())
                .set(Alarm::getConfirmTime, LocalDateTime.now()));
        if (rows == 0) {
            throw new BizException(ErrorCode.ALARM_ALREADY_HANDLED);
        }
        auditService.recordAsync(user, "ALARM_CONFIRM", alarm.getAlarmNo(), "SUCCESS", "确认告警");
        log.info("告警 {} 已由 {} 确认", alarm.getAlarmNo(), user.realName());
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Alarm close(AlarmHandleCmd cmd) {
        LoginUser user = UserContext.require();
        Alarm alarm = requireAlarm(cmd.alarmId());
        dataScopeGuard.assertLab(alarm.getLabId());

        // BR-008：必须选择结果且说明不少于 10 字
        String desc = cmd.handleDesc() == null ? "" : cmd.handleDesc().trim();
        if (desc.length() < MIN_DESC_LENGTH) {
            throw new BizException(ErrorCode.HANDLE_DESC_TOO_SHORT);
        }
        HandleResult result;
        try {
            result = HandleResult.of(cmd.handleResult());
        } catch (IllegalArgumentException e) {
            throw new BizException(ErrorCode.BAD_REQUEST, "处置结果只能为误报 / 已处理 / 需维修");
        }

        AlarmStatus status = AlarmStatus.of(alarm.getStatus());
        if (status == AlarmStatus.CLOSED) {
            throw new BizException(ErrorCode.ALARM_ALREADY_HANDLED);
        }
        // 未确认直接关闭属于常见操作（现场已处理完再补录），这里自动补一次确认记录
        if (status == AlarmStatus.PENDING) {
            confirm(alarm.getId());
            alarm = requireAlarm(alarm.getId());
        }

        LocalDateTime now = LocalDateTime.now();
        int durationSec = (int) Duration.between(alarm.getAlarmTime(), now).getSeconds();

        AlarmHandle handle = new AlarmHandle();
        handle.setAlarmId(alarm.getId());
        handle.setHandleResult(result.getCode());
        handle.setHandleDesc(desc);
        handle.setPhotoUrl(cmd.photoUrl());
        handle.setHandleBy(user.userId());
        handle.setHandleTime(now);
        handle.setDurationSec(durationSec);
        handleMapper.insert(handle);

        // 关闭同样是条件更新，防止并发产生两条处置记录
        int rows = alarmMapper.update(null, new LambdaUpdateWrapper<Alarm>()
                .eq(Alarm::getId, alarm.getId())
                .ne(Alarm::getStatus, AlarmStatus.CLOSED.getCode())
                .set(Alarm::getStatus, AlarmStatus.CLOSED.getCode())
                .set(Alarm::getConfirmBy, alarm.getConfirmBy() == null ? user.userId() : alarm.getConfirmBy()));
        if (rows == 0) {
            throw new BizException(ErrorCode.ALARM_ALREADY_HANDLED);
        }

        // 需维修：生成站内维修提醒并通知管理员（UC-M03-006 步骤 6）
        if (result == HandleResult.NEED_REPAIR) {
            Metric metric = alarm.getMetricId() > 0 ? metricMapper.selectById(alarm.getMetricId()) : null;
            log.warn("[维修提醒] 告警 {} 判定需维修，测点：{}，处置人：{}", alarm.getAlarmNo(),
                    metric == null ? "网关离线" : metric.getName(), user.realName());
            alarmChannel.broadcast("REPAIR", Map.of(
                    "alarmId", alarm.getId(), "alarmNo", alarm.getAlarmNo(),
                    "level", AlarmLevel.of(alarm.getAlarmLevel()).getCode(),
                    "metricName", metric == null ? "网关离线" : metric.getName(),
                    "desc", desc));
        }

        auditService.record(user, "ALARM_HANDLE", alarm.getAlarmNo(), "SUCCESS",
                result.getLabel() + "：" + desc);
        log.info("告警 {} 已关闭，结果={}，处置时长 {} 秒", alarm.getAlarmNo(), result.getLabel(), durationSec);
        return requireAlarm(alarm.getId());
    }

    private Alarm requireAlarm(Long alarmId) {
        Alarm alarm = alarmMapper.selectById(alarmId);
        if (alarm == null) {
            throw new BizException(ErrorCode.ALARM_NOT_FOUND);
        }
        return alarm;
    }
}
