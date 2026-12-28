-- ============================================================================
-- 演示环境建表脚本（H2，MODE=MySQL）
-- 与 sql/schema-mysql.sql 字段、约束、索引完全一致，仅去掉 MySQL 专有语法。
-- 字段含义详见 SRS 6.2 数据字典；本脚本仅新增 3 个实现必需的扩展字段，已在注释中标明。
-- ============================================================================

-- ---------------------------- 角色表 ----------------------------
CREATE TABLE IF NOT EXISTS sys_role (
    id          BIGINT       NOT NULL AUTO_INCREMENT,
    role_code   VARCHAR(20)  NOT NULL,              -- ROLE-01/02/03，与 SRS 表 2-1 一致
    role_name   VARCHAR(50)  NOT NULL,
    perms       VARCHAR(500) NOT NULL,              -- 权限码，逗号分隔，供 RBAC 切面校验
    role_level  TINYINT      NOT NULL DEFAULT 3,    -- 1 管理员 / 2 负责人 / 3 巡检员
    PRIMARY KEY (id),
    CONSTRAINT uk_role_code UNIQUE (role_code)
);

-- ---------------------------- 用户表 ----------------------------
CREATE TABLE IF NOT EXISTS sys_user (
    id          BIGINT       NOT NULL AUTO_INCREMENT,
    username    VARCHAR(32)  NOT NULL,
    password    VARCHAR(100) NOT NULL,              -- bcrypt(cost=10) 密文
    real_name   VARCHAR(30)  NOT NULL,
    phone       VARCHAR(120),                       -- AES-256 密文，页面脱敏展示
    role_id     BIGINT       NOT NULL,
    last_login  DATETIME,
    status      TINYINT      NOT NULL DEFAULT 1,
    PRIMARY KEY (id),
    CONSTRAINT uk_user_name UNIQUE (username)
);

-- ---------------------------- 用户—实验室数据权限（n:m） ----------------------------
CREATE TABLE IF NOT EXISTS sys_user_lab (
    id       BIGINT NOT NULL AUTO_INCREMENT,
    user_id  BIGINT NOT NULL,
    lab_id   BIGINT NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT uk_user_lab UNIQUE (user_id, lab_id)
);

-- ---------------------------- 楼层表 ----------------------------
CREATE TABLE IF NOT EXISTS t_floor (
    id          BIGINT      NOT NULL AUTO_INCREMENT,
    building    VARCHAR(30) NOT NULL,
    floor_no    TINYINT     NOT NULL,
    plan_url    VARCHAR(255),
    scale_ratio DECIMAL(6, 2) DEFAULT 1.00,
    PRIMARY KEY (id),
    CONSTRAINT uk_floor UNIQUE (building, floor_no)
);

-- ---------------------------- 实验室表 ----------------------------
CREATE TABLE IF NOT EXISTS t_lab (
    id         BIGINT      NOT NULL AUTO_INCREMENT,
    lab_code   VARCHAR(20) NOT NULL,
    lab_name   VARCHAR(50) NOT NULL,
    floor_id   BIGINT      NOT NULL,
    manager_id BIGINT,
    risk_level TINYINT     NOT NULL DEFAULT 2,      -- 1 低 / 2 中 / 3 高
    area       DECIMAL(6, 2),
    status     TINYINT     NOT NULL DEFAULT 1,
    created_at DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    CONSTRAINT uk_lab_code UNIQUE (lab_code)
);

-- ---------------------------- 网关表 ----------------------------
CREATE TABLE IF NOT EXISTS t_gateway (
    id             BIGINT      NOT NULL AUTO_INCREMENT,
    gw_sn          VARCHAR(32) NOT NULL,
    lab_id         BIGINT      NOT NULL,
    secret_cipher  VARCHAR(128) NOT NULL,           -- 预置密钥 AES-256 密文，接口永不回传
    fw_version     VARCHAR(20),
    online_status  TINYINT     NOT NULL DEFAULT 0,
    last_heartbeat DATETIME,
    token_expire   DATETIME,
    status         TINYINT     NOT NULL DEFAULT 1,
    created_at     DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    CONSTRAINT uk_gw_sn UNIQUE (gw_sn)
);

-- ---------------------------- 设备表 ----------------------------
CREATE TABLE IF NOT EXISTS t_device (
    id          BIGINT      NOT NULL AUTO_INCREMENT,
    dev_code    VARCHAR(32) NOT NULL,
    gw_id       BIGINT      NOT NULL,
    lab_id      BIGINT      NOT NULL,               -- 冗余字段，用于数据权限过滤
    dev_type    VARCHAR(20) NOT NULL,               -- TH/SMOKE/GAS/DOOR
    model       VARCHAR(50),
    install_pos VARCHAR(100),
    calib_date  DATE,
    status      TINYINT     NOT NULL DEFAULT 1,
    PRIMARY KEY (id),
    CONSTRAINT uk_dev_code UNIQUE (dev_code)
);

-- ---------------------------- 测点表 ----------------------------
CREATE TABLE IF NOT EXISTS t_metric (
    id          BIGINT      NOT NULL AUTO_INCREMENT,
    metric_code VARCHAR(40) NOT NULL,
    dev_id      BIGINT      NOT NULL,
    name        VARCHAR(50) NOT NULL,
    unit        VARCHAR(10),
    range_min   DECIMAL(10, 2),
    range_max   DECIMAL(10, 2),
    coord_x     DECIMAL(6, 3),                      -- 0—1 归一化平面坐标
    coord_y     DECIMAL(6, 3),
    status      TINYINT     NOT NULL DEFAULT 1,
    PRIMARY KEY (id),
    CONSTRAINT uk_metric_code UNIQUE (metric_code)
);

-- ---------------------------- 规则表 ----------------------------
CREATE TABLE IF NOT EXISTS t_rule (
    id           BIGINT       NOT NULL AUTO_INCREMENT,
    metric_id    BIGINT       NOT NULL,
    rule_type    VARCHAR(20)  NOT NULL DEFAULT 'THRESHOLD',
    expression   VARCHAR(255) NOT NULL,             -- 如 temp>60 或 temp>35 && duration>=60
    alarm_level  TINYINT      NOT NULL DEFAULT 3,
    duration_sec INT          NOT NULL DEFAULT 0,
    silence_sec  INT          NOT NULL DEFAULT 300,
    enabled      TINYINT      NOT NULL DEFAULT 1,
    created_by   BIGINT,
    created_at   DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id)
);

-- ---------------------------- 告警表 ----------------------------
CREATE TABLE IF NOT EXISTS t_alarm (
    id              BIGINT        NOT NULL AUTO_INCREMENT,
    alarm_no        VARCHAR(32)   NOT NULL,          -- ALyyyymmdd-0001
    metric_id       BIGINT        NOT NULL,          -- 网关离线类告警固定为 0
    lab_id          BIGINT        NOT NULL,
    rule_id         BIGINT,
    alarm_type      VARCHAR(20)   NOT NULL DEFAULT 'METRIC',  -- 扩展字段：METRIC/GATEWAY_OFFLINE
    alarm_level     TINYINT       NOT NULL DEFAULT 3,
    trigger_value   DECIMAL(10, 2) NOT NULL DEFAULT 0,
    threshold_value DECIMAL(10, 2),
    alarm_time      DATETIME      NOT NULL,
    status          TINYINT       NOT NULL DEFAULT 0, -- 0 待确认 / 1 处置中 / 2 已关闭
    repeat_count    INT           NOT NULL DEFAULT 1,
    notify_result   VARCHAR(100),
    confirm_by      BIGINT,
    confirm_time    DATETIME,                        -- 扩展字段：确认时间，用于处置时长口径
    last_hit_time   DATETIME      NOT NULL,          -- 扩展字段：最近一次命中时间，用于去抖合并
    PRIMARY KEY (id),
    CONSTRAINT uk_alarm_no UNIQUE (alarm_no)
);
CREATE INDEX IF NOT EXISTS idx_alarm_lab_time ON t_alarm (lab_id, alarm_time);
CREATE INDEX IF NOT EXISTS idx_alarm_status ON t_alarm (status);

-- ---------------------------- 处置记录表（与告警一对一） ----------------------------
CREATE TABLE IF NOT EXISTS t_alarm_handle (
    id            BIGINT       NOT NULL AUTO_INCREMENT,
    alarm_id      BIGINT       NOT NULL,
    handle_result TINYINT      NOT NULL,             -- 1 误报 / 2 已处理 / 3 需维修
    handle_desc   VARCHAR(500) NOT NULL,
    photo_url     VARCHAR(255),
    handle_by     BIGINT       NOT NULL,
    handle_time   DATETIME     NOT NULL,
    duration_sec  INT          NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT uk_handle_alarm UNIQUE (alarm_id)
);

-- ---------------------------- 审计日志表 ----------------------------
CREATE TABLE IF NOT EXISTS t_audit_log (
    id            BIGINT       NOT NULL AUTO_INCREMENT,
    operator_id   BIGINT,
    operator_name VARCHAR(50),
    action        VARCHAR(50)  NOT NULL,             -- LOGIN/CONFIG_CHANGE/ALARM_HANDLE/EXPORT
    target        VARCHAR(100),
    result        VARCHAR(20)  NOT NULL,
    detail        VARCHAR(500),
    ip            VARCHAR(64),
    created_at    DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id)
);
CREATE INDEX IF NOT EXISTS idx_audit_time ON t_audit_log (created_at);

-- ---------------------------- 遥测表（仅演示用） ----------------------------
-- 生产环境该数据写入 TDengine 超级表 st_telemetry（见 sql/tdengine.sql），严禁写入 MySQL。
CREATE TABLE IF NOT EXISTS t_telemetry (
    metric_id BIGINT        NOT NULL,
    ts        DATETIME      NOT NULL,               -- 采集时间，同一测点同一秒唯一（BR-009）
    val       DECIMAL(10, 3) NOT NULL,
    q         TINYINT       NOT NULL DEFAULT 0,     -- 0 正常 / 1 越量程或可疑值
    PRIMARY KEY (metric_id, ts)
);
