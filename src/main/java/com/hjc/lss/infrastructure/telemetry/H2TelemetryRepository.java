package com.hjc.lss.infrastructure.telemetry;

import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * 时序仓储的演示实现（H2，MODE=MySQL）。
 *
 * <p>只用于教学演示：让项目在没有 TDengine 的电脑上也能跑通“写入 → 曲线 → 降采样 → 清理”全流程。
 * 语义与 TDengine 实现保持一致：
 * <ul>
 *   <li>同一测点同一秒重复写入覆盖旧值（对应 TDengine 以 ts 为主键的覆盖语义，满足 BR-009）；</li>
 *   <li>1 分钟降采样用 {@code DATE_TRUNC('MINUTE', ts) + AVG(val)} 完成，与 TDengine 的
 *       {@code INTERVAL(1m)} 等价。</li>
 * </ul>
 * <b>生产环境严禁用本实现承载遥测数据</b>（SRS 2.4（5）明确遥测不得写入关系库）。</p>
 */
@Repository
@ConditionalOnProperty(name = "lss.telemetry.store", havingValue = "h2", matchIfMissing = true)
public class H2TelemetryRepository implements TelemetryRepository {

    private final JdbcTemplate jdbcTemplate;

    public H2TelemetryRepository(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @Override
    public int batchInsert(List<TelemetryRow> rows) {
        if (rows == null || rows.isEmpty()) {
            return 0;
        }
        List<Object[]> args = new ArrayList<>(rows.size());
        for (TelemetryRow row : rows) {
            args.add(new Object[]{row.metricId(), Timestamp.valueOf(row.ts()), row.val(), row.q()});
        }
        // MERGE ... KEY 等价于“存在则更新、不存在则插入”，天然实现同秒覆盖
        jdbcTemplate.batchUpdate(
                "MERGE INTO t_telemetry (metric_id, ts, val, q) KEY (metric_id, ts) VALUES (?, ?, ?, ?)", args);
        return rows.size();
    }

    @Override
    public List<TelemetryRow> queryRaw(Long metricId, LocalDateTime from, LocalDateTime to, int limit) {
        return jdbcTemplate.query(
                "SELECT metric_id, ts, val, q FROM t_telemetry WHERE metric_id = ? AND ts >= ? AND ts <= ? "
                        + "ORDER BY ts LIMIT ?",
                (rs, i) -> new TelemetryRow(rs.getLong("metric_id"), 0L,
                        rs.getTimestamp("ts").toLocalDateTime(), rs.getBigDecimal("val"), rs.getInt("q")),
                metricId, Timestamp.valueOf(from), Timestamp.valueOf(to), limit);
    }

    @Override
    public List<TelemetryRow> queryDownsampled(Long metricId, LocalDateTime from, LocalDateTime to) {
        return jdbcTemplate.query(
                "SELECT DATE_TRUNC('MINUTE', ts) AS bucket, AVG(val) AS v FROM t_telemetry "
                        + "WHERE metric_id = ? AND ts >= ? AND ts <= ? GROUP BY bucket ORDER BY bucket",
                (rs, i) -> new TelemetryRow(metricId, 0L, rs.getTimestamp("bucket").toLocalDateTime(),
                        rs.getBigDecimal("v"), 0),
                metricId, Timestamp.valueOf(from), Timestamp.valueOf(to));
    }

    @Override
    public int purgeBefore(LocalDateTime time) {
        return jdbcTemplate.update("DELETE FROM t_telemetry WHERE ts < ?", Timestamp.valueOf(time));
    }

    @Override
    public String type() {
        return "H2（演示）";
    }
}
