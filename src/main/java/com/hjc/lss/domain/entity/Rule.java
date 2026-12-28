package com.hjc.lss.domain.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.time.LocalDateTime;

/**
 * 阈值规则与复合条件实体，对应表 t_rule（SRS 表 6-6）。
 *
 * <p>本类只做数据载体：不含业务判断，业务规则一律落在 service 层，
 * 以保证“数据—规则—流程”三层职责清晰、便于单元测试。</p>
 */
@TableName("t_rule")
public class Rule {

    /** 主键 */
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 所属测点，关联 t_metric.id */
    private Long metricId;

    /** 类型：THRESHOLD 阈值 / COMPOSITE 复合 */
    private String ruleType;

    /** 条件表达式，由 RuleExpressionParser 解析，如 temp>50 && duration>=60 */
    private String expression;

    /** 告警等级：1 / 2 / 3（BR-004） */
    private Integer alarmLevel;

    /** 持续满足时间（秒），0 表示立即触发 */
    private Integer durationSec;

    /** 去抖抑制窗口（秒，BR-005 默认 300） */
    private Integer silenceSec;

    /** 是否启用：1 启用 / 0 停用 */
    private Integer enabled;

    /** 创建人，关联 sys_user.id */
    private Long createdBy;

    /** 创建时间 */
    private LocalDateTime createdAt;

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public Long getMetricId() {
        return metricId;
    }

    public void setMetricId(Long metricId) {
        this.metricId = metricId;
    }

    public String getRuleType() {
        return ruleType;
    }

    public void setRuleType(String ruleType) {
        this.ruleType = ruleType;
    }

    public String getExpression() {
        return expression;
    }

    public void setExpression(String expression) {
        this.expression = expression;
    }

    public Integer getAlarmLevel() {
        return alarmLevel;
    }

    public void setAlarmLevel(Integer alarmLevel) {
        this.alarmLevel = alarmLevel;
    }

    public Integer getDurationSec() {
        return durationSec;
    }

    public void setDurationSec(Integer durationSec) {
        this.durationSec = durationSec;
    }

    public Integer getSilenceSec() {
        return silenceSec;
    }

    public void setSilenceSec(Integer silenceSec) {
        this.silenceSec = silenceSec;
    }

    public Integer getEnabled() {
        return enabled;
    }

    public void setEnabled(Integer enabled) {
        this.enabled = enabled;
    }

    public Long getCreatedBy() {
        return createdBy;
    }

    public void setCreatedBy(Long createdBy) {
        this.createdBy = createdBy;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(LocalDateTime createdAt) {
        this.createdAt = createdAt;
    }

    @Override
    public String toString() {
        return "Rule{" + "id=" + id + '}';
    }
}
