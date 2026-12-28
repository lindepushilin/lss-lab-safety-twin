package com.hjc.lss.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.hjc.lss.domain.entity.Gateway;
import com.hjc.lss.domain.entity.Lab;
import com.hjc.lss.domain.vo.LinkStatVO;
import com.hjc.lss.mapper.GatewayMapper;
import com.hjc.lss.mapper.LabMapper;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import org.springframework.stereotype.Service;

/**
 * 采集链路自监控（FR-M02-005，P2 扩展功能）。
 *
 * <p>统计口径：各网关的无效报文、过期报文、平均上报时延、本轮离线时长。
 * 数据只存内存：这是运维看板用的“近期状态”，重启归零可接受；需要长期留存时应写入
 * 独立的监控表或接入 Prometheus。</p>
 */
@Service
public class LinkMonitorService {

    private final Map<String, Counter> counters = new ConcurrentHashMap<>();
    private final GatewayMapper gatewayMapper;
    private final LabMapper labMapper;

    public LinkMonitorService(GatewayMapper gatewayMapper, LabMapper labMapper) {
        this.gatewayMapper = gatewayMapper;
        this.labMapper = labMapper;
    }

    /** 记录一次报文的处理结果 */
    public void onPayload(String gwSn, int accepted, int invalid, int expired, long delaySeconds) {
        Counter counter = counters.computeIfAbsent(gwSn, k -> new Counter());
        counter.accepted.addAndGet(accepted);
        counter.invalid.addAndGet(invalid);
        counter.expired.addAndGet(expired);
        if (accepted > 0) {
            counter.delaySum.addAndGet(Math.max(delaySeconds, 0));
            counter.delayCount.incrementAndGet();
        }
    }

    /** 心跳到达：清除离线标记 */
    public void onHeartbeat(String gwSn) {
        Counter counter = counters.computeIfAbsent(gwSn, k -> new Counter());
        counter.offlineSince = null;
    }

    /** 判定离线时记录起点，用于计算离线时长 */
    public void markOffline(String gwSn) {
        Counter counter = counters.computeIfAbsent(gwSn, k -> new Counter());
        if (counter.offlineSince == null) {
            counter.offlineSince = LocalDateTime.now();
        }
    }

    /** 汇总所有网关的链路状态 */
    public List<LinkStatVO> stat() {
        List<Gateway> gateways = gatewayMapper.selectList(new LambdaQueryWrapper<Gateway>().orderByAsc(Gateway::getGwSn));
        List<LinkStatVO> result = new ArrayList<>();
        for (Gateway gateway : gateways) {
            Counter counter = counters.computeIfAbsent(gateway.getGwSn(), k -> new Counter());
            Lab lab = labMapper.selectById(gateway.getLabId());
            long offlineMinutes = counter.offlineSince == null ? 0
                    : Duration.between(counter.offlineSince, LocalDateTime.now()).toMinutes();
            double avgDelay = counter.delayCount.get() == 0 ? 0
                    : (double) counter.delaySum.get() / counter.delayCount.get();
            result.add(new LinkStatVO(gateway.getGwSn(), lab == null ? "-" : lab.getLabName(),
                    gateway.getOnlineStatus() != null && gateway.getOnlineStatus() == 1,
                    gateway.getLastHeartbeat(), offlineMinutes,
                    Math.round(avgDelay * 10) / 10.0, counter.invalid.get(), counter.expired.get()));
        }
        return result;
    }

    /** 单网关计数器 */
    private static class Counter {
        private final AtomicLong accepted = new AtomicLong();
        private final AtomicLong invalid = new AtomicLong();
        private final AtomicLong expired = new AtomicLong();
        private final AtomicLong delaySum = new AtomicLong();
        private final AtomicLong delayCount = new AtomicLong();
        private volatile LocalDateTime offlineSince;
    }
}
