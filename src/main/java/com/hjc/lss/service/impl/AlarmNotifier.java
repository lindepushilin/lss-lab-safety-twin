package com.hjc.lss.service.impl;

import com.hjc.lss.service.NotifyService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;

/**
 * 异步通知触发器。
 *
 * <p>单独抽一个 Bean 的原因：Spring 的 {@code @Async} 依赖代理，同一个类内部调用
 * {@code this.asyncMethod()} 不会走代理，注解会失效。把通知放在独立组件里，
 * 由 {@link AlarmServiceImpl} 跨 Bean 调用，才能确保真正异步。</p>
 *
 * <p>为什么必须异步：告警生成时延要求 ≤ 1 s，而短信/企业微信单次调用可能耗时 3 s，
 * 同步发送会把告警落库到推送完成的时间拉长到秒级，违反指标。</p>
 */
@Component
public class AlarmNotifier {

    private static final Logger log = LoggerFactory.getLogger(AlarmNotifier.class);

    private final NotifyService notifyService;
    private final com.hjc.lss.mapper.AlarmMapper alarmMapper;

    public AlarmNotifier(NotifyService notifyService, com.hjc.lss.mapper.AlarmMapper alarmMapper) {
        this.notifyService = notifyService;
        this.alarmMapper = alarmMapper;
    }

    /** 异步发送并把结果写回告警记录，失败只记日志，不影响告警本身 */
    @Async("notifyExecutor")
    public void notifyAsync(Long alarmId) {
        try {
            // 竞态说明：本方法跑在 @Async 线程里，触发时机可能早于“告警插入”事务提交，
            // 此时 selectById 查不到刚生成的记录，会误记一条 notify_result = “告警不存在”。
            // 这里最多等 1 s（5 × 200 ms）让事务先提交，再发通知。
            for (int i = 0; i < 5 && alarmMapper.selectById(alarmId) == null; i++) {
                Thread.sleep(200);
            }
            String summary = notifyService.notifyByLevel(alarmId);
            com.hjc.lss.domain.entity.Alarm update = new com.hjc.lss.domain.entity.Alarm();
            update.setId(alarmId);
            update.setNotifyResult(summary);
            alarmMapper.updateById(update);
        } catch (InterruptedException ie) {
            Thread.currentThread().interrupt();
            log.warn("告警 {} 通知等待被中断", alarmId);
        } catch (Exception e) {
            log.error("告警 {} 通知失败", alarmId, e);
        }
    }
}
