package com.hjc.lss.infrastructure.telemetry;

import com.hjc.lss.config.LssProperties;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Statement;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Repository;

/**
 * 时序仓储的生产实现（TDengine 3.2，走 REST/JDBC 连接 6041 端口）。
 *
 * <p>写入模型：每个测点一张子表 {@code t_metric_{metricId}}，用
 * {@code INSERT INTO ... USING st_telemetry TAGS (metricId, labId)} 自动建表并打标签。
 * 同一子表同一时间戳重复写入会覆盖，正好满足 BR-009“超频按 1 秒窗口取均值后入库”。</p>
 *
 * <p>连接策略：每次写入从 {@link DriverManager} 取短连接，原因是 TDengine 的批量写入本身很快，
 * 而长连接在平台重启、网络抖动后需要额外的探活逻辑；演示规模（30 测点 / 5 秒）下短连接足够，
 * 规模扩大后应替换为 HikariCP + TAOS-RS 数据源。</p>
 */
@Repository
@ConditionalOnProperty(name = "lss.telemetry.store", havingValue = "tdengine")
public class TdengineTelemetryRepository implements TelemetryRepository {

    private static final Logger log = LoggerFactory.getLogger(TdengineTelemetryRepository.class);

    private final String url;
    private final String user;
    private final String password;

    public TdengineTelemetryRepository(LssProperties props) {
        this.url = props.getTelemetry().tdengineUrl();
        this.user = props.getTelemetry().tdengineUser();
        this.password = props.getTelemetry().tdenginePassword();
        log.info("遥测存储使用 TDengine：{}", url);
    }

    private Connection open() throws Exception {
        return DriverManager.getConnection(url, user, password);
    }

    @Override
    public int batchInsert(List<TelemetryRow> rows) {
        if (rows == null || rows.isEmpty()) {
            return 0;
        }
        // 一个批次可能包含多个测点，而子表是按测点划分的，因此先按 metricId 分组再写入
        Map<Long, List<TelemetryRow>> grouped = rows.stream()
                .collect(Collectors.groupingBy(TelemetryRow::metricId, LinkedHashMap::new, Collectors.toList()));
        int total = 0;
        try (Connection conn = open()) {
            for (Map.Entry<Long, List<TelemetryRow>> entry : grouped.entrySet()) {
                List<TelemetryRow> group = entry.getValue();
                // 单条 SQL 写多行：VALUES (...)(...)，减少网络往返
                StringBuilder sql = new StringBuilder("INSERT INTO lss.t_metric_").append(entry.getKey())
                        .append(" USING lss.st_telemetry TAGS (?, ?) VALUES ");
                for (int i = 0; i < group.size(); i++) {
                    if (i > 0) {
                        sql.append(' ');
                    }
                    sql.append("(?,?,?)");
                }
                try (PreparedStatement ps = conn.prepareStatement(sql.toString())) {
                    int idx = 1;
                    ps.setLong(idx++, entry.getKey());
                    ps.setLong(idx++, group.get(0).labId());
                    for (TelemetryRow row : group) {
                        ps.setTimestamp(idx++, Timestamp.valueOf(row.ts()));
                        ps.setBigDecimal(idx++, row.val());
                        ps.setInt(idx++, row.q());
                    }
                    total += ps.executeUpdate();
                }
            }
            return total;
        } catch (Exception e) {
            log.error("TDengine 写入失败，交由上层进入重试队列：{}", e.getMessage());
            throw new IllegalStateException("时序库写入失败", e);
        }
    }

    @Override
    public List<TelemetryRow> queryRaw(Long metricId, LocalDateTime from, LocalDateTime to, int limit) {
        String sql = "SELECT ts, val, q FROM lss.t_metric_" + metricId
                + " WHERE ts >= ? AND ts <= ? ORDER BY ts LIMIT " + limit;
        return query(sql, metricId, from, to, 0);
    }

    @Override
    public List<TelemetryRow> queryDownsampled(Long metricId, LocalDateTime from, LocalDateTime to) {
        // TDengine 的 INTERVAL(1m) 窗口聚合，等价于关系库的 GROUP BY 分钟桶
        String sql = "SELECT _wstart AS ts, AVG(val) AS val, 0 AS q FROM lss.st_telemetry "
                + "WHERE metric_id = ? AND ts >= ? AND ts <= ? INTERVAL(1m)";
        return query(sql, metricId, from, to, 1);
    }

    private List<TelemetryRow> query(String sql, Long metricId, LocalDateTime from, LocalDateTime to, int mode) {
        List<TelemetryRow> list = new ArrayList<>();
        try (Connection conn = open(); PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setObject(1, Timestamp.valueOf(from));
            ps.setObject(2, Timestamp.valueOf(to));
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    list.add(new TelemetryRow(metricId, 0L, rs.getTimestamp("ts").toLocalDateTime(),
                            rs.getBigDecimal("val"), mode == 0 ? rs.getInt("q") : 0));
                }
            }
        } catch (Exception e) {
            log.warn("TDengine 查询失败 metricId={}：{}", metricId, e.getMessage());
            throw new IllegalStateException("历史数据暂不可用", e);
        }
        return list;
    }

    @Override
    public int purgeBefore(LocalDateTime time) {
        try (Connection conn = open(); Statement st = conn.createStatement()) {
            // TDengine 的 DELETE 按时间范围删除，返回被删除的行数
            return st.executeUpdate("DELETE FROM lss.st_telemetry WHERE ts < " + time);
        } catch (Exception e) {
            log.warn("TDengine 清理失败：{}", e.getMessage());
            return 0;
        }
    }

    @Override
    public String type() {
        return "TDengine";
    }
}
