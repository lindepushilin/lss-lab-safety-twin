package com.hjc.lss.job;

import com.hjc.lss.config.LssProperties;
import com.hjc.lss.infrastructure.telemetry.TelemetryRepository;
import java.time.LocalDateTime;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 遥测数据保留与清理任务（BR-007）。
 *
 * <p>原始数据只保留 {@code lss.telemetry.raw-retention-days}（默认 30 天），
 * 每天凌晨 03:10 清理。保留策略的依据：告警处置与责任追溯一般在一个月内完成，
 * 更长的趋势分析用 1 分钟降采样表（TDengine 里由流式计算持续写入，永久保留）。</p>
 *
 * <p>为什么放在凌晨：删除是重操作（TDengine 的 DELETE 会重写数据文件），
 * 避开采集高峰与演示时段；同时批量删除加 LIMIT 分批在实现类里处理，避免一次性锁表。</p>
 */
@Component
public class TelemetryCleanJob {

    private static final Logger log = LoggerFactory.getLogger(TelemetryCleanJob.class);

    private final TelemetryRepository telemetryRepository;
    private final LssProperties properties;

    public TelemetryCleanJob(TelemetryRepository telemetryRepository, LssProperties properties) {
        this.telemetryRepository = telemetryRepository;
        this.properties = properties;
    }

    /** 每天 03:10 执行 */
    @Scheduled(cron = "0 10 3 * * ?")
    public void run() {
        int days = properties.getTelemetry().rawRetentionDays();
        LocalDateTime deadline = LocalDateTime.now().minusDays(days);
        try {
            int deleted = telemetryRepository.purgeBefore(deadline);
            log.info("清理 {} 之前的遥测数据 {} 条（存储={}）", deadline, deleted, telemetryRepository.type());
        } catch (Exception e) {
            log.error("遥测清理任务执行失败", e);
        }
    }
}
