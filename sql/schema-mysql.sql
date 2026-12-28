-- ============================================================================
-- 生产环境建表脚本（MySQL 8.0，utf8mb4）
-- 依据 SRS 6.2 数据字典；表名 t_ 前缀，字段小写下划线，主键 bigint 自增。
-- 执行顺序：本脚本 → sql/tdengine.sql（时序库）→ 由运维初始化首个管理员账号。
-- ============================================================================
CREATE DATABASE IF NOT EXISTS `lss` DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci;
USE `lss`;

-- ---------------------------- 角色 / 用户 / 数据权限 ----------------------------
CREATE TABLE IF NOT EXISTS `sys_role` (
  `id`         BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
  `role_code`  VARCHAR(20)  NOT NULL COMMENT '角色编码：ROLE-01 管理员 / ROLE-02 负责人 / ROLE-03 巡检员',
  `role_name`  VARCHAR(50)  NOT NULL COMMENT '角色名称',
  `perms`      VARCHAR(500) NOT NULL COMMENT '权限码集合，逗号分隔，* 表示全部',
  `role_level` TINYINT      NOT NULL DEFAULT 3 COMMENT '权限级别：1 高 / 2 中 / 3 低',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_role_code` (`role_code`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '角色表';

CREATE TABLE IF NOT EXISTS `sys_user` (
  `id`         BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
  `username`   VARCHAR(32)  NOT NULL COMMENT '登录账号',
  `password`   VARCHAR(100) NOT NULL COMMENT 'bcrypt(cost=10) 口令密文',
  `real_name`  VARCHAR(30)  NOT NULL COMMENT '真实姓名',
  `phone`      VARCHAR(120) DEFAULT NULL COMMENT '手机号 AES-256 密文',
  `role_id`    BIGINT       NOT NULL COMMENT '角色，关联 sys_role.id',
  `last_login` DATETIME     DEFAULT NULL COMMENT '最近登录时间',
  `status`     TINYINT      NOT NULL DEFAULT 1 COMMENT '1 启用 / 0 禁用',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_user_name` (`username`),
  KEY `idx_user_role` (`role_id`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '用户表';

CREATE TABLE IF NOT EXISTS `sys_user_lab` (
  `id`      BIGINT NOT NULL AUTO_INCREMENT,
  `user_id` BIGINT NOT NULL COMMENT '用户，关联 sys_user.id',
  `lab_id`  BIGINT NOT NULL COMMENT '可见实验室，关联 t_lab.id',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_user_lab` (`user_id`, `lab_id`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '用户-实验室数据权限表（n:m）';

-- ---------------------------- 空间与设备台账 ----------------------------
CREATE TABLE IF NOT EXISTS `t_floor` (
  `id`          BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
  `building`    VARCHAR(30)  NOT NULL COMMENT '楼栋名称',
  `floor_no`    TINYINT      NOT NULL COMMENT '层号，地下为负值',
  `plan_url`    VARCHAR(255) DEFAULT NULL COMMENT '平面图资源地址',
  `scale_ratio` DECIMAL(6, 2) DEFAULT 1.00 COMMENT '平面图与实际尺寸比例',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_floor` (`building`, `floor_no`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '楼层表';

CREATE TABLE IF NOT EXISTS `t_lab` (
  `id`         BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
  `lab_code`   VARCHAR(20)  NOT NULL COMMENT '实验室编号，如 LAB-A301',
  `lab_name`   VARCHAR(50)  NOT NULL COMMENT '实验室名称',
  `floor_id`   BIGINT       NOT NULL COMMENT '所属楼层，关联 t_floor.id',
  `manager_id` BIGINT       DEFAULT NULL COMMENT '负责人，关联 sys_user.id',
  `risk_level` TINYINT      NOT NULL DEFAULT 2 COMMENT '风险等级：1 低 / 2 中 / 3 高',
  `area`       DECIMAL(6, 2) DEFAULT NULL COMMENT '面积（㎡）',
  `status`     TINYINT      NOT NULL DEFAULT 1 COMMENT '1 启用 / 0 停用',
  `created_at` DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_lab_code` (`lab_code`),
  KEY `idx_lab_floor` (`floor_id`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '实验室表';

CREATE TABLE IF NOT EXISTS `t_gateway` (
  `id`             BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
  `gw_sn`          VARCHAR(32)  NOT NULL COMMENT '网关序列号，全局唯一',
  `lab_id`         BIGINT       NOT NULL COMMENT '所属实验室，关联 t_lab.id',
  `secret_cipher`  VARCHAR(128) NOT NULL COMMENT '预置密钥 AES-256 密文，接口永不回传',
  `fw_version`     VARCHAR(20)  DEFAULT NULL COMMENT '固件版本号',
  `online_status`  TINYINT      NOT NULL DEFAULT 0 COMMENT '1 在线 / 0 离线',
  `last_heartbeat` DATETIME     DEFAULT NULL COMMENT '最后一次心跳时间',
  `token_expire`   DATETIME     DEFAULT NULL COMMENT '接入令牌到期时间',
  `status`         TINYINT      NOT NULL DEFAULT 1 COMMENT '1 启用 / 0 停用',
  `created_at`     DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_gw_sn` (`gw_sn`),
  KEY `idx_gw_lab` (`lab_id`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '网关表';

CREATE TABLE IF NOT EXISTS `t_device` (
  `id`          BIGINT      NOT NULL AUTO_INCREMENT COMMENT '主键',
  `dev_code`    VARCHAR(32) NOT NULL COMMENT '设备编号，网关内唯一',
  `gw_id`       BIGINT      NOT NULL COMMENT '所属网关，关联 t_gateway.id',
  `lab_id`      BIGINT      NOT NULL COMMENT '所属实验室（冗余，权限过滤用）',
  `dev_type`    VARCHAR(20) NOT NULL COMMENT 'TH 温湿度 / SMOKE 烟雾 / GAS 可燃气体 / DOOR 门磁',
  `model`       VARCHAR(50) DEFAULT NULL COMMENT '设备型号',
  `install_pos` VARCHAR(100) DEFAULT NULL COMMENT '安装位置描述',
  `calib_date`  DATE        DEFAULT NULL COMMENT '最近校准日期',
  `status`      TINYINT     NOT NULL DEFAULT 1 COMMENT '1 启用 / 0 停用',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_dev_code` (`dev_code`),
  KEY `idx_dev_gw` (`gw_id`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '设备表';

CREATE TABLE IF NOT EXISTS `t_metric` (
  `id`          BIGINT      NOT NULL AUTO_INCREMENT COMMENT '主键',
  `metric_code` VARCHAR(40) NOT NULL COMMENT '测点编码，设备编号 + 物理量',
  `dev_id`      BIGINT      NOT NULL COMMENT '所属设备，关联 t_device.id',
  `name`        VARCHAR(50) NOT NULL COMMENT '测点名称，如“温度”',
  `unit`        VARCHAR(10) DEFAULT NULL COMMENT '单位，如 ℃、%LEL',
  `range_min`   DECIMAL(10, 2) DEFAULT NULL COMMENT '量程下限',
  `range_max`   DECIMAL(10, 2) DEFAULT NULL COMMENT '量程上限',
  `coord_x`     DECIMAL(6, 3) DEFAULT NULL COMMENT '平面图 X 坐标（0—1 归一化）',
  `coord_y`     DECIMAL(6, 3) DEFAULT NULL COMMENT '平面图 Y 坐标（0—1 归一化）',
  `status`      TINYINT     NOT NULL DEFAULT 1 COMMENT '1 启用 / 0 停用',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_metric_code` (`metric_code`),
  KEY `idx_metric_dev` (`dev_id`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '测点表';

-- ---------------------------- 规则与告警 ----------------------------
CREATE TABLE IF NOT EXISTS `t_rule` (
  `id`           BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
  `metric_id`    BIGINT       NOT NULL COMMENT '所属测点，关联 t_metric.id',
  `rule_type`    VARCHAR(20)  NOT NULL DEFAULT 'THRESHOLD' COMMENT 'THRESHOLD 阈值 / COMPOSITE 复合',
  `expression`   VARCHAR(255) NOT NULL COMMENT '条件表达式，如 temp>50 && duration>=60',
  `alarm_level`  TINYINT      NOT NULL DEFAULT 3 COMMENT '告警等级：1 / 2 / 3',
  `duration_sec` INT          NOT NULL DEFAULT 0 COMMENT '持续满足时间（秒），0 立即触发',
  `silence_sec`  INT          NOT NULL DEFAULT 300 COMMENT '去抖抑制窗口（秒）',
  `enabled`      TINYINT      NOT NULL DEFAULT 1 COMMENT '1 启用 / 0 停用',
  `created_by`   BIGINT       DEFAULT NULL COMMENT '创建人，关联 sys_user.id',
  `created_at`   DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  PRIMARY KEY (`id`),
  KEY `idx_rule_metric` (`metric_id`, `enabled`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '规则表';

CREATE TABLE IF NOT EXISTS `t_alarm` (
  `id`              BIGINT        NOT NULL AUTO_INCREMENT COMMENT '主键',
  `alarm_no`        VARCHAR(32)   NOT NULL COMMENT '告警编号，如 AL20261214-0001',
  `metric_id`       BIGINT        NOT NULL COMMENT '触发测点；网关离线类告警固定 0',
  `lab_id`          BIGINT        NOT NULL COMMENT '所属实验室（冗余，按实验室统计）',
  `rule_id`         BIGINT        DEFAULT NULL COMMENT '命中规则，关联 t_rule.id',
  `alarm_type`      VARCHAR(20)   NOT NULL DEFAULT 'METRIC' COMMENT '扩展字段：METRIC / GATEWAY_OFFLINE',
  `alarm_level`     TINYINT       NOT NULL DEFAULT 3 COMMENT '等级：1 / 2 / 3',
  `trigger_value`   DECIMAL(10, 2) NOT NULL DEFAULT 0 COMMENT '触发时实测值',
  `threshold_value` DECIMAL(10, 2) DEFAULT NULL COMMENT '触发时阈值快照',
  `alarm_time`      DATETIME      NOT NULL COMMENT '告警发生时间',
  `status`          TINYINT       NOT NULL DEFAULT 0 COMMENT '0 待确认 / 1 处置中 / 2 已关闭',
  `repeat_count`    INT           NOT NULL DEFAULT 1 COMMENT '合并次数（持续告警累加）',
  `notify_result`   VARCHAR(100)  DEFAULT NULL COMMENT '通知结果摘要',
  `confirm_by`      BIGINT        DEFAULT NULL COMMENT '确认人，关联 sys_user.id',
  `confirm_time`    DATETIME      DEFAULT NULL COMMENT '扩展字段：确认时间，用于处置时长口径',
  `last_hit_time`   DATETIME      NOT NULL COMMENT '扩展字段：最近命中时间，用于去抖合并',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_alarm_no` (`alarm_no`),
  KEY `idx_alarm_lab_time` (`lab_id`, `alarm_time`),
  KEY `idx_alarm_status` (`status`),
  KEY `idx_alarm_metric_level` (`metric_id`, `alarm_level`, `last_hit_time`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '告警表';

CREATE TABLE IF NOT EXISTS `t_alarm_handle` (
  `id`            BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
  `alarm_id`      BIGINT       NOT NULL COMMENT '关联告警，一对一',
  `handle_result` TINYINT      NOT NULL COMMENT '1 误报 / 2 已处理 / 3 需维修',
  `handle_desc`   VARCHAR(500) NOT NULL COMMENT '处置说明，不少于 10 字',
  `photo_url`     VARCHAR(255) DEFAULT NULL COMMENT '现场照片地址',
  `handle_by`     BIGINT       NOT NULL COMMENT '处置人，关联 sys_user.id',
  `handle_time`   DATETIME     NOT NULL COMMENT '处置完成时间',
  `duration_sec`  INT          NOT NULL COMMENT '处置时长（秒）',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_handle_alarm` (`alarm_id`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '处置记录表';

CREATE TABLE IF NOT EXISTS `t_audit_log` (
  `id`            BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
  `operator_id`   BIGINT       DEFAULT NULL COMMENT '操作人',
  `operator_name` VARCHAR(50)  DEFAULT NULL COMMENT '操作人姓名快照',
  `action`        VARCHAR(50)  NOT NULL COMMENT '动作：LOGIN / CONFIG_CHANGE / ALARM_HANDLE / EXPORT',
  `target`        VARCHAR(100) DEFAULT NULL COMMENT '操作对象',
  `result`        VARCHAR(20)  NOT NULL COMMENT 'SUCCESS / FAIL',
  `detail`        VARCHAR(500) DEFAULT NULL COMMENT '详情',
  `ip`            VARCHAR(64)  DEFAULT NULL COMMENT '来源 IP',
  `created_at`    DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '发生时间',
  PRIMARY KEY (`id`),
  KEY `idx_audit_time` (`created_at`),
  KEY `idx_audit_operator` (`operator_name`, `created_at`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '审计日志表（仅追加，保留 180 天）';
