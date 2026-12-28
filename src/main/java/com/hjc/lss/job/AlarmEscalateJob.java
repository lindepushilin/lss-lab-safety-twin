package com.hjc.lss.job;

import com.hjc.lss.config.LssProperties;
import com.hjc.lss.service.AlarmService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 告警超时升级任务（BR-006）。
 *
 * <p>规则：二级/三级告警在 {@code lss.alarm.confirm-timeout-minutes}（默认 10 分钟）内无人确认，
 * 自动升级为一级并重新推送——现场没人看屏时，这是唯一能兜住风险的手段。</p>
 *
 * <p>调度：每 60 s 扫一次。用 fixedDelay 而不是 fixedRate，是为了让上一轮跑完再计时，
 * 避免告警积压时任务叠着跑。多实例部署时应加分布式锁（ShedLock），否则会重复升级。</p>
 */
@Component
public class AlarmEscalateJob {

    private static final Logger log = LoggerFactory.getLogger(AlarmEscalateJob.class);

    private final AlarmService alarmService;
    private final LssProperties properties;

    public AlarmEscalateJob(AlarmService alarmService, LssProperties properties) {
        this.alarmService = alarmService;
        this.properties = properties;
    }

    /** 每分钟扫描一次超时未确认告警 */
    @Scheduled(fixedDelay = 60_000, initialDelay = 30_000)
    public void run() {
        int minutes = properties.getAlarm().confirmTimeoutMinutes();
        try {
            int upgraded = alarmService.escalateTimeout(minutes);
            if (upgraded > 0) {
                log.warn("超时未确认升级：{} 条（阈值 {} 分钟）", upgraded, minutes);
            }
        } catch (Exception e) {
            // 定时任务不能因为一次异常就停摆：记录后等下一轮
            log.error("告警升级任务执行失败", e);
        }
    }
}
