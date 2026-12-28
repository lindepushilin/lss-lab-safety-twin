package com.hjc.lss.engine;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.stereotype.Component;

/**
 * 条件持续时间跟踪器（BR-004、BR-005 的基础能力）。
 *
 * <p>“温度越上限持续 60 s 才告警”要求引擎记住“该规则从什么时候开始连续命中”。
 * 这里用“规则 + 测点”为键记录首次命中时间，一旦某次采样不命中就清除计时，
 * 对应 UC-M03-002 异常流 2a“持续时间不足 → 丢弃本次判定”。</p>
 *
 * <p>状态放在进程内：断网补传、平台重启会重新计时，属于可接受的保守行为
 * （宁可晚报，不可误报）。多实例部署时可迁移到 Redis 的 {@code HSETNX + TTL}。</p>
 */
@Component
public class DurationTracker {

    /** key = ruleId:metricId → 首次命中时间 */
    private final Map<String, LocalDateTime> firstHit = new ConcurrentHashMap<>();

    /**
     * 更新并返回连续满足秒数。
     *
     * @param ruleId   规则 ID
     * @param metricId 测点 ID
     * @param hit      本次采样下“数值条件”是否满足
     * @param now      采样时间（补传时使用报文时间，保证回放可复现）
     * @return 连续满足秒数；本次不满足返回 -1
     */
    public long secondsSatisfied(Long ruleId, Long metricId, boolean hit, LocalDateTime now) {
        String key = ruleId + ":" + metricId;
        if (!hit) {
            firstHit.remove(key);
            return -1;
        }
        LocalDateTime start = firstHit.computeIfAbsent(key, k -> now);
        if (now.isBefore(start)) {
            // 补传的历史数据时间早于计时起点：以报文时间为准重新计时
            firstHit.put(key, now);
            return 0;
        }
        return Duration.between(start, now).getSeconds();
    }

    /** 显式复位，用于规则修改或测点停用后清除历史计时 */
    public void reset(Long ruleId, Long metricId) {
        firstHit.remove(ruleId + ":" + metricId);
    }
}
