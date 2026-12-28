package com.hjc.lss.service;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.stereotype.Service;

/**
 * 断网补传幂等服务（FR-M02-004，BR-010 的配套能力）。
 *
 * <p>网关断网期间把数据缓存到本地（≥ 24 h），恢复后按时间序补传。补传必然出现重复：
 * 网关没收到 PUBACK 就会重发（UC-M02-001 异常流 5a）。平台按
 * <b>“网关序列号 + 报文序号”</b> 做幂等，重复报文直接丢弃并计入统计。</p>
 *
 * <p>实现：每网关维护最近 5000 个报文序号的环形窗口。只记“最近”而不是全量，
 * 是因为网关序号单调递增，超过 5000 条的重复属于人为构造，无需为它付出内存代价。</p>
 */
@Service
public class BackfillService {

    private static final int WINDOW_SIZE = 5000;

    /** gwSn → 最近报文序号窗口（按插入顺序淘汰最旧的） */
    private final Map<String, LinkedHashMap<Long, Boolean>> windows = new ConcurrentHashMap<>();

    /**
     * 受理一个报文序号。
     *
     * @return true 表示首次出现（正常入库）；false 表示重复报文（按幂等丢弃）
     */
    public boolean accept(String gwSn, long seq) {
        LinkedHashMap<Long, Boolean> window = windows.computeIfAbsent(gwSn,
                k -> new LinkedHashMap<>(WINDOW_SIZE * 2, 0.75f) {
                    @Override
                    protected boolean removeEldestEntry(Map.Entry<Long, Boolean> eldest) {
                        return size() > WINDOW_SIZE;
                    }
                });
        synchronized (window) {
            if (window.containsKey(seq)) {
                return false;
            }
            window.put(seq, Boolean.TRUE);
            return true;
        }
    }

    /** 已处理的最大序号，用于日志与链路自监控 */
    public long lastSeq(String gwSn) {
        LinkedHashMap<Long, Boolean> window = windows.get(gwSn);
        if (window == null || window.isEmpty()) {
            return 0;
        }
        synchronized (window) {
            return window.keySet().stream().mapToLong(Long::longValue).max().orElse(0);
        }
    }
}
