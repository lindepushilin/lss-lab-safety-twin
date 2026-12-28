package com.hjc.lss.domain.dto;

import java.math.BigDecimal;

/**
 * 告警草稿：规则引擎的输出、告警服务的输入。
 *
 * <p>{@code RuleEngine.evaluate} 是纯函数（无数据库访问、无副作用），只产出草稿；
 * 由 {@code AlarmService.raise} 负责生成告警编号、去抖合并、落库与通知。
 * 这样的拆分让规则引擎可以用单元测试直接覆盖，不依赖 Spring 容器（SRS 5.3 契约）。</p>
 *
 * @param metricId  触发测点
 * @param labId     所属实验室（由测点所属设备反查，勿信任报文）
 * @param ruleId    命中规则
 * @param level     告警等级 1/2/3
 * @param value     触发时实测值
 * @param threshold 阈值快照（验收要求告警记录中留存 60 ℃ 这类快照）
 * @param reason    命中说明，用于通知正文，如“温度 65.0 ℃ 超过一级阈值 60.0 ℃”
 */
public record AlarmDraft(Long metricId, Long labId, Long ruleId, int level,
                         BigDecimal value, BigDecimal threshold, String reason) {
}
