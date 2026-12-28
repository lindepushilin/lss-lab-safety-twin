package com.hjc.lss.infrastructure.telemetry;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.stereotype.Component;

/**
 * 测点最新值缓存。
 *
 * <p>看板与孪生大屏每秒都要读“最新值”，如果每次都查时序库，30 个测点 × 每秒刷新会打出
 * 大量时序查询。这里在内存里保存最新一份，读放大为 0；写入方在遥测入库成功后更新。</p>
 *
 * <p>为什么不用 Redis：SRS 2.3 确实规划了 Redis，但“最新值”是幂等的可重建缓存，
 * 单实例部署时进程内 Map 的延迟更低；多实例或需要跨进程共享时，把本类替换为 Redis 实现即可
 * （接口只有 3 个方法）。</p>
 */
@Component
public class LatestValueStore {

    private final Map<Long, Latest> store = new ConcurrentHashMap<>();

    /** 更新最新值；q=1 的可疑数据同样写入，但前端会以灰点展示 */
    public void update(Long metricId, BigDecimal value, int quality, LocalDateTime ts) {
        store.put(metricId, new Latest(value, quality, ts));
    }

    /** 取最新值，未上报过返回 null（前端显示“等待数据”而不是 0） */
    public Latest get(Long metricId) {
        return store.get(metricId);
    }

    /** 全量快照，供孪生大屏首屏渲染 */
    public Map<Long, Latest> snapshot() {
        return Map.copyOf(store);
    }

    /**
     * 清空缓存（仅演练台“一键复位”使用）。
     *
     * <p>复位后所有测点回到“等待数据”状态，孪生与看板会置灰并提示数据暂停，
     * 这比继续展示上一轮的残留值更符合“重新开演”的预期。</p>
     */
    public void clear() {
        store.clear();
    }

    /**
     * 最新值快照。
     *
     * @param value 数值
     * @param quality 质量位
     * @param ts    采集时间，用于判断“数据暂停”（超过 90 s 未更新）
     */
    public record Latest(BigDecimal value, int quality, LocalDateTime ts) {
    }
}
