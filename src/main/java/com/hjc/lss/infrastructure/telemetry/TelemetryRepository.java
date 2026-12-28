package com.hjc.lss.infrastructure.telemetry;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 时序数据仓储接口（依赖倒置）。
 *
 * <p>SRS 2.4（5）要求遥测必须写 TDengine，但演示环境不可能随身带一个 TDengine，
 * 因此把“存哪”抽成接口，业务层只依赖本接口：
 * <ul>
 *   <li>{@code TdengineTelemetryRepository}：生产实现，JDBC 写入超级表子表；</li>
 *   <li>{@code H2TelemetryRepository}：演示实现，字段与语义完全对齐（同秒覆盖、1 分钟降采样）。</li>
 * </ul>
 * 切换只改配置 {@code lss.telemetry.store}，业务代码零改动。</p>
 */
public interface TelemetryRepository {

    /** 批量写入；返回实际写入条数。同一 (metricId, ts) 重复写入按覆盖处理 */
    int batchInsert(List<TelemetryRow> rows);

    /** 查原始曲线，按时间升序，最多 limit 条（近 2 小时看板用） */
    List<TelemetryRow> queryRaw(Long metricId, LocalDateTime from, LocalDateTime to, int limit);

    /** 查 1 分钟降采样曲线（24 小时约 1440 点，指标要求 ≤ 1.5 s） */
    List<TelemetryRow> queryDownsampled(Long metricId, LocalDateTime from, LocalDateTime to);

    /** 清理早于指定时间的原始数据，返回删除条数（BR-007：保留 30 天） */
    int purgeBefore(LocalDateTime time);

    /** 实现类型标识，打印在启动日志里，便于确认当前用的是哪套存储 */
    String type();
}
