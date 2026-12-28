package com.hjc.lss.config;

import java.util.concurrent.Executor;
import java.util.concurrent.ThreadPoolExecutor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

/**
 * 线程池配置。
 *
 * <p>SRS 4.3（5）要求“告警链路使用独立线程池与独立队列，不被报表等长任务阻塞”，
 * 因此这里拆成三个池，互不抢占：
 * <ul>
 *   <li>{@code notifyExecutor}：告警通知发送，任务短但可能超时，核心 4 线程；</li>
 *   <li>{@code auditExecutor}：审计落库，量大且可丢，队列满时由调用线程降级写日志；</li>
 *   <li>{@code reportExecutor}：Excel 导出等长任务，单线程串行，避免打满 CPU。</li>
 * </ul>
 * 拒绝策略统一用 {@link ThreadPoolExecutor.CallerRunsPolicy}：
 * 队列满时由调用方执行，形成天然背压，绝不静默丢任务。</p>
 */
@Configuration
public class AsyncConfig {

    @Bean("notifyExecutor")
    public Executor notifyExecutor() {
        return build("notify-", 4, 8, 500);
    }

    @Bean("auditExecutor")
    public Executor auditExecutor() {
        return build("audit-", 1, 2, 2000);
    }

    @Bean("reportExecutor")
    public Executor reportExecutor() {
        return build("report-", 1, 1, 50);
    }

    private Executor build(String prefix, int core, int max, int queue) {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(core);
        executor.setMaxPoolSize(max);
        executor.setQueueCapacity(queue);
        executor.setThreadNamePrefix(prefix);
        executor.setRejectedExecutionHandler(new ThreadPoolExecutor.CallerRunsPolicy());
        executor.setWaitForTasksToCompleteOnShutdown(true);
        executor.setAwaitTerminationSeconds(20);
        executor.initialize();
        return executor;
    }
}
