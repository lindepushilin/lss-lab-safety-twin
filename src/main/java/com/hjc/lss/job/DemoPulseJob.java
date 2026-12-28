package com.hjc.lss.job;

import com.hjc.lss.service.DemoSimulator;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Profile;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 本地数据源“保鲜”任务（仅 local profile）。
 *
 * <p>要解决的问题：IDEA 的 Database 工具里看到的 {@code t_telemetry.ts} 如果停在几天前，
 * 这份数据源在答辩时是站不住的。本任务每 10 秒（{@code lss.demo.pulse-seconds}）向所有
 * 有网关的实验室注入一批正常值报文，于是：
 * <ul>
 *   <li>{@code t_telemetry} 的最大时间戳始终等于当前时刻，曲线持续向右生长；</li>
 *   <li>{@code t_gateway.last_seen_at} 持续刷新，网关不会误判离线；</li>
 *   <li>看板“最新值”、孪生大屏都是刚刚采集到的真实链路数据。</li>
 * </ul></p>
 *
 * <p>为什么只注入正常值：自动注入越限值会每 10 秒造一条告警，把告警中心淹掉。
 * 越限演示仍然走手动入口 {@code POST /api/demo/simulate?scene=smoke}，
 * 由演示者控制节奏。</p>
 *
 * <p>为什么 demo profile 也开：答辩跑的是 {@code demo}，以前只有 {@code local} 保鲜，
 * 结果启动 90 秒后所有测点被判"数据中断"、网关被判离线，风险概览一片灰。
 * 现在两个演示 profile 都保鲜；<b>副作用是手动注入的越限值会在下一轮回落</b>——
 * 但告警按 BR-011 不会自动关单，红色挂账仍在，正好可以现场讲
 * "指标回落 ≠ 自动关单，必须人工复核"。</p>
 */
@Component
@Profile({"local", "demo"})
public class DemoPulseJob {

    private static final Logger log = LoggerFactory.getLogger(DemoPulseJob.class);

    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm:ss");

    private final DemoSimulator demoSimulator;
    private int counter;

    public DemoPulseJob(DemoSimulator demoSimulator) {
        this.demoSimulator = demoSimulator;
    }

    /** fixedDelayString 里的 ${...}000 是“秒 × 1000”的写法，等价于 10 秒 */
    @Scheduled(initialDelayString = "5000", fixedDelayString = "${lss.demo.pulse-seconds:10}000")
    public void pulse() {
        List<Long> labs = demoSimulator.labsWithGateway();
        if (labs.isEmpty()) {
            return;
        }
        int accepted = 0;
        for (Long labId : labs) {
            accepted += demoSimulator.simulate(labId, "normal").accepted();
        }
        // 每 6 次（约 1 分钟）打一行日志，避免刷屏但能确认任务在跑
        if (++counter % 6 == 0) {
            log.info("本地数据保鲜：{} 注入 {} 个实验室、{} 条测点数据", TIME.format(LocalDateTime.now()),
                    labs.size(), accepted);
        }
    }
}
