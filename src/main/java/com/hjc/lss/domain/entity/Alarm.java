package com.hjc.lss.domain.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 告警记录与处理状态实体，对应表 t_alarm（SRS 表 6-7）。
 *
 * <p>本类只做数据载体：不含业务判断，业务规则一律落在 service 层，
 * 以保证“数据—规则—流程”三层职责清晰、便于单元测试。</p>
 */
@TableName("t_alarm")
public class Alarm {

    /** 主键 */
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 告警编号，格式 ALyyyymmdd-0001 */
    private String alarmNo;

    /** 触发测点；网关离线类告警固定为 0 */
    private Long metricId;

    /** 所属实验室（冗余字段，便于按实验室统计） */
    private Long labId;

    /** 命中规则，关联 t_rule.id */
    private Long ruleId;

    /** 告警类型：METRIC 测点越限 / GATEWAY_OFFLINE 网关离线 */
    private String alarmType;

    /** 等级：1 一级 / 2 二级 / 3 三级 */
    private Integer alarmLevel;

    /** 触发时的实测值 */
    private BigDecimal triggerValue;

    /** 触发时的阈值快照（验收要求留存） */
    private BigDecimal thresholdValue;

    /** 告警发生时间 */
    private LocalDateTime alarmTime;

    /** 状态：0 待确认 / 1 处置中 / 2 已关闭 */
    private Integer status;

    /** 合并次数（持续告警累加，BR-005） */
    private Integer repeatCount;

    /** 通知结果摘要，如“企业微信成功/短信失败” */
    private String notifyResult;

    /** 确认人，关联 sys_user.id */
    private Long confirmBy;

    /** 确认时间，用于计算处置时长 */
    private LocalDateTime confirmTime;

    /** 最近一次命中时间，去抖合并的时间基准 */
    private LocalDateTime lastHitTime;

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public String getAlarmNo() {
        return alarmNo;
    }

    public void setAlarmNo(String alarmNo) {
        this.alarmNo = alarmNo;
    }

    public Long getMetricId() {
        return metricId;
    }

    public void setMetricId(Long metricId) {
        this.metricId = metricId;
    }

    public Long getLabId() {
        return labId;
    }

    public void setLabId(Long labId) {
        this.labId = labId;
    }

    public Long getRuleId() {
        return ruleId;
    }

    public void setRuleId(Long ruleId) {
        this.ruleId = ruleId;
    }

    public String getAlarmType() {
        return alarmType;
    }

    public void setAlarmType(String alarmType) {
        this.alarmType = alarmType;
    }

    public Integer getAlarmLevel() {
        return alarmLevel;
    }

    public void setAlarmLevel(Integer alarmLevel) {
        this.alarmLevel = alarmLevel;
    }

    public BigDecimal getTriggerValue() {
        return triggerValue;
    }

    public void setTriggerValue(BigDecimal triggerValue) {
        this.triggerValue = triggerValue;
    }

    public BigDecimal getThresholdValue() {
        return thresholdValue;
    }

    public void setThresholdValue(BigDecimal thresholdValue) {
        this.thresholdValue = thresholdValue;
    }

    public LocalDateTime getAlarmTime() {
        return alarmTime;
    }

    public void setAlarmTime(LocalDateTime alarmTime) {
        this.alarmTime = alarmTime;
    }

    public Integer getStatus() {
        return status;
    }

    public void setStatus(Integer status) {
        this.status = status;
    }

    public Integer getRepeatCount() {
        return repeatCount;
    }

    public void setRepeatCount(Integer repeatCount) {
        this.repeatCount = repeatCount;
    }

    public String getNotifyResult() {
        return notifyResult;
    }

    public void setNotifyResult(String notifyResult) {
        this.notifyResult = notifyResult;
    }

    public Long getConfirmBy() {
        return confirmBy;
    }

    public void setConfirmBy(Long confirmBy) {
        this.confirmBy = confirmBy;
    }

    public LocalDateTime getConfirmTime() {
        return confirmTime;
    }

    public void setConfirmTime(LocalDateTime confirmTime) {
        this.confirmTime = confirmTime;
    }

    public LocalDateTime getLastHitTime() {
        return lastHitTime;
    }

    public void setLastHitTime(LocalDateTime lastHitTime) {
        this.lastHitTime = lastHitTime;
    }

    @Override
    public String toString() {
        return "Alarm{" + "id=" + id + '}';
    }
}
