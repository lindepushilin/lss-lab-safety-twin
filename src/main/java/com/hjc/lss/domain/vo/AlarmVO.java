package com.hjc.lss.domain.vo;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 告警列表行（告警中心、大屏右侧列表、孪生弹窗共用）。
 *
 * <p>等级与状态的“中文名 + 颜色”在服务端算好：一是避免每个页面各写一套映射，
 * 二是保证 BR-011 的固定配色不被前端改错。</p>
 *
 * <p>{@code alarmTime} 是首次触发时间，{@code lastHitTime} 是去抖合并窗口内最近一次命中时间
 * （BR-005）：告警中心把两者都展示出来，才能直接看出“这条告警被合并了多少次、还在不在持续”。</p>
 */
public record AlarmVO(
        Long id,
        String alarmNo,
        Long labId,
        String labName,
        Long metricId,
        String metricName,
        String devCode,
        String unit,
        int level,
        String levelLabel,
        String color,
        BigDecimal triggerValue,
        BigDecimal thresholdValue,
        LocalDateTime alarmTime,
        LocalDateTime lastHitTime,
        int status,
        String statusLabel,
        int repeatCount,
        String notifyResult,
        String handleResultLabel,
        Integer durationSec) {
}
