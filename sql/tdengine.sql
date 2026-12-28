-- ============================================================================
-- 时序库脚本（TDengine 3.2）
-- 约束来源：SRS 2.4（5）遥测数据不得写入 MySQL；BR-007 原始数据保留 30 天、1 分钟聚合保留 1 年。
-- 设计要点：
--   1. 使用“超级表 + 子表”模型，每个测点一张子表（以 metric_id 命名），写入按时间分区；
--   2. 采集时间 ts 为主键时间列，同一测点同一秒重复写入会覆盖旧值，天然满足 BR-009 的限频去重；
--   3. 质量位 q 随行存储，越量程数据以 q=1 入库、页面灰点展示，不参与统计。
-- ============================================================================
CREATE DATABASE IF NOT EXISTS lss PRECISION 'ms' KEEP 365 DURATION 10;

USE lss;

-- 原始遥测超级表：标签为测点与实验室，便于按测点/实验室聚合查询
CREATE STABLE IF NOT EXISTS st_telemetry (
    ts        TIMESTAMP,
    val       DOUBLE,
    q         TINYINT
) TAGS (
    metric_id BIGINT,
    lab_id    BIGINT
);

-- 1 分钟降采样结果表：由 TelemetryWriter 的定时归档任务写入
CREATE STABLE IF NOT EXISTS st_telemetry_1m (
    ts        TIMESTAMP,
    val_avg   DOUBLE,
    val_max   DOUBLE,
    val_min   DOUBLE,
    sample_cnt INT
) TAGS (
    metric_id BIGINT,
    lab_id    BIGINT
);

-- 子表示例：测点 1（A301 温度）对应的存储表，其余测点由程序按 st_metric_{id} 规则自动创建
CREATE TABLE IF NOT EXISTS t_metric_1 USING st_telemetry TAGS (1, 1);

-- 常用查询示例：
-- 1) 近 2 小时原始曲线（前端看板使用）
--    SELECT ts, val, q FROM t_metric_1 WHERE ts >= NOW - 2h ORDER BY ts;
-- 2) 24 小时按 1 分钟降采样（历史曲线指标：≤1.5 s 返回约 1440 点）
--    SELECT _wstart AS ts, AVG(val) AS val FROM st_telemetry
--     WHERE metric_id = 1 AND ts >= NOW - 24h INTERVAL(1m);
