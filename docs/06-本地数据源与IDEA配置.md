# IDEA 数据源与本地库说明（IntelliJ IDEA 2026.1.3）

> 本文件说明桌面 `课设项目` 工程里已经在 IDEA 里配好的数据库数据源，以及"库里的数据为什么是真实、来电即新"的原因。
> 环境：Windows + IntelliJ IDEA 2026.1.3（IU-261.25134.95）+ H2 2.2.224 + JDK 17 编译目标。

---

## 一、IDEA 里已经配好的数据源

| 项目 | 值 |
| --- | --- |
| 数据源名称 | `LSS 本地库(H2)` |
| 驱动 | H2（IDEA 内置驱动，已下载，`org.h2.Driver`） |
| 连接类型 | Embedded（H2 文件库） |
| 用户 / 口令 | `sa` / 空口令 |
| 库文件 | `lss/data/lssdb.mv.db`（随工程走的相对路径） |
| JDBC URL | `jdbc:h2:file:$PROJECT_DIR$/lss/data/lssdb;MODE=MySQL;DATABASE_TO_LOWER=TRUE;AUTO_SERVER=TRUE;DB_CLOSE_DELAY=-1` |
| 已内省结果 | ServerVersion **2.2.224**，数据库 `lssdb`，schema `public`，**13 张表** |

打开方式：IDEA 右侧 `Database` 面板 → 双击 `LSS 本地库(H2)` 或点 `+`→`数据源` 查看；展开后可见
`sys_role / sys_user / sys_user_lab / t_floor / t_lab / t_gateway / t_device / t_metric / t_rule / t_alarm / t_alarm_handle / t_audit_log / t_telemetry`。

数据源配置存放在工程内，随工程一起提交/拷贝即可复用：

```
课设项目\.idea\dataSources\data_sources_history.xml                        ← 连接信息（URL/用户/驱动）
课设项目\.idea\dataSources\9c9e893f-....xml                                ← IDEA 内省出的库结构模型
```

> 换电脑或换工程目录后如果连不上，只需要改 `路径` 一处：指向新的 `<工程>\lss\data\lssdb.mv.db`。

---

## 二、为什么用 H2 文件库，而不是 MySQL

1. 本机没有 MySQL/MariaDB 服务（3306 未监听），装一个需要管理员权限且要单独配端口、账号；
2. 毕设答辩要"打开就能看"，H2 文件库零安装、IDEA 自带驱动、数据落盘不丢；
3. 工程里保留了 `sql/schema-mysql.sql` 与 `application-prod.yml`，生产形态仍是 MySQL + TDengine，演示库只是把存储实现换掉（`lss.telemetry.store=h2`），业务代码一行没改。

`AUTO_SERVER=TRUE` 是关键：它让 **应用进程** 和 **IDEA 的数据库会话** 能同时连同一个文件库（H2 会自动开一个本地 TCP 服务并写 `lssdb.lock.db`）。不加这个参数，应用运行时 IDEA 连进来会报 `Database may be already in use`。

---

## 三、数据为什么"真实有效"（不是手填的假数据）

库里所有业务数据都由代码跑出来：

1. **基础数据**：`LocalDataInitializer` 首次启动时执行 `db/schema-h2.sql` 建表、`db/data-h2.sql` 灌种子（3 角色 / 3 账号 / 1 楼栋 3 层 / 5 实验室 / 5 网关 / 26 台设备 / 31 个测点 / 38 条规则 / 19 条历史告警 + 19 条处置）；第二次启动检测到已有数据就跳过，不会重复插或撞主键。
2. **遥测数据**：`TelemetryWarmup` 启动时按 1 分钟粒度回填**最近 2 小时**的 31 个测点数据（约 3720 行），数值按温度/湿度/烟雾/可燃气体/有毒气体/漏液/粉尘/风速/炉温的真实量级和日周期波形生成，时间戳是真实的过去两小时。
3. **持续保鲜**：`DemoPulseJob` 每 **10 秒**调用 `DemoSimulator`，向 5 个实验室各注入一批正常报文（每轮 31 条），走的是和真实 MQTT 完全相同的链路（`TelemetryService.ingest` → 校验 → 限频 → 规则判定 → 写库 → 更新孪生快照）。所以 `t_telemetry.ts` 的最大值永远约等于"现在"，`t_gateway.last_heartbeat` 也一直刷新。

实测（2026-12-25 12:12，文件库 `lss\data\lssdb.mv.db` 重建后，直接连库查询）：

```
select 'device' t, count(*) c from t_device union all select 'metric', count(*) from t_metric
union all select 'rule', count(*) from t_rule union all select 'alarm', count(*) from t_alarm
union all select 'handle', count(*) from t_alarm_handle union all select 'gateway', count(*) from t_gateway
union all select 'lab', count(*) from t_lab union all select 'telemetry', count(*) from t_telemetry;
-- device 26 | metric 31 | rule 38 | alarm 19 | handle 19 | gateway 5 | lab 5 | telemetry 3844

select max(ts) newest, datediff('SECOND', max(ts), now()) lag_s from t_telemetry;
-- 2026-12-25 12:12:18 | 7      ← 数据滞后 7 秒，保鲜任务在工作
```

`t_alarm` 的 19 条是**种子里预置的近 7 天历史告警**（供告警中心做趋势与处置耗时统计），全部 `status=2` 已关闭；运行时保鲜只注入正常值，不再新增告警，避免每 10 秒造一条假警把告警中心淹掉。要现场造告警请用演练台逐测点注入（`POST /api/demo/inject`，`labId` 传数字）。

---

## 四、启动方式（local profile）

应用必须用 `local` profile 启动，才会用到这个文件库；默认的 `demo` profile 是内存库，重启即清空。

**方式 A：命令行（已验证可跑）**

```powershell
cd C:\Users\34760\Desktop\课设项目\lss
java -jar ..\lss-1.0.0.jar --spring.profiles.active=local
```

**方式 B：IDEA 里跑源码**

1. 打开 `lss/src/main/java/com/hjc/lss/LssApplication.java`；
2. 运行配置里把 `Active profiles` 填 `local`（或用 VM 参数 `-Dspring.profiles.active=local`）；
3. Working directory 设为 `$MODULE_WORKING_DIR$`（即 `lss` 目录），这样库文件仍然落在 `lss/data/`。

启动后可访问：`http://localhost:8080/index.html`（演示控制台）、`http://localhost:8080/h2-console`（H2 网页控制台，JDBC URL 同上，用户 `sa` 空口令）。

---

## 五、怎么让数据随时"更新一批"

| 目的 | 操作 |
| --- | --- |
| 正常值刷新（看板/曲线） | 什么都不用做，`DemoPulseJob` 每 10 秒自动注入 |
| 跳绳式越限演示 | `POST http://localhost:8080/api/demo/simulate?scene=smoke`（烟雾）、`?scene=temp`（65 ℃）、`?scene=gas`（40 %LEL）、`?scene=door`（门磁） |
| 想立刻看到告警数据 | 先触发上面任一场景，再在 IDEA 控制台执行 `select * from t_alarm order by alarm_time desc;` |
| 想清空重来 | 停掉应用，删除 `lss/data/` 整个目录，重新启动（会重新建表+灌种子+回填 2 小时） |
| 想关掉自动注入 | `application-local.yml` 里把 `lss.demo.pulse-seconds` 设成很大的值，或把 `lss.demo.warmup` 设为 `false` |

---

## 六、在 IDEA 控制台里常用的验证 SQL

```sql
-- 1. 各表行数一览
select 't_telemetry' t, count(*) c from t_telemetry
union all select 't_alarm', count(*) from t_alarm
union all select 't_audit_log', count(*) from t_audit_log
union all select 't_metric', count(*) from t_metric
union all select 't_rule', count(*) from t_rule;

-- 2. 数据新鲜度（newest_ts 应≈当前时间，误差 < 1 分钟）
select max(ts) as newest_ts, datediff('SECOND', max(ts), now()) as lag_seconds from t_telemetry;

-- 3. 各测点最新值
select m.metric_code, t.val, t.ts
from t_telemetry t join t_metric m on m.id = t.metric_id
where (t.metric_id, t.ts) in (select metric_id, max(ts) from t_telemetry group by metric_id)
order by m.metric_code;

-- 4. 实验室与网关
select l.lab_code, l.lab_name, g.gw_sn, g.online_status, g.last_heartbeat
from t_gateway g join t_lab l on l.id = g.lab_id;
```

---

## 七、常见问题

| 现象 | 原因与处理 |
| --- | --- |
| `Database may be already in use` | URL 少了 `AUTO_SERVER=TRUE`，补上即可（应用和 IDEA 才能同时连） |
| `未找到驱动程序类 'org.h2.Driver'` | 驱动没下载：数据源窗口点 `下载`，或 `驱动程序` 页签里添加本地 jar（`D:\Maven\repository\com\h2database\h2\2.2.224\h2-2.2.224.jar`） |
| 表是空的 | 应用没启动 / 启动时用的是 `demo`（内存库）。确认 `--spring.profiles.active=local`，且 `lss/data/lssdb.mv.db` 存在 |
| 曲线只有历史没有新点 | `DemoPulseJob` 没跑：确认 profile 是 `local`，且 `lss.demo.pulse-seconds` 有值 |
| 换了工程目录后连不上 | 数据源 `路径` 还是旧绝对路径，改成新的 `lss\data\lssdb.mv.db` |
| 中文显示成乱码 | 用 IDEA 控制台查询不会乱；用命令行 `org.h2.tools.Shell` 时加 `-Dfile.encoding=UTF-8` |

---

## 八、本次配置留下的工程改动

| 文件 | 作用 |
| --- | --- |
| `lss/src/main/resources/application-local.yml` | 新增 local profile：文件库 + AUTO_SERVER + 回填/保鲜开关 |
| `lss/src/main/java/com/hjc/lss/infrastructure/LocalDataInitializer.java` | 幂等建表 + 仅空库时灌种子 |
| `lss/src/main/java/com/hjc/lss/infrastructure/TelemetryWarmup.java` | 启动回填最近 2 小时遥测 |
| `lss/src/main/java/com/hjc/lss/job/DemoPulseJob.java` | 每 10 秒注入一批正常报文，保持数据时效 |
| `lss/src/main/java/com/hjc/lss/service/DemoSimulator.java` | 从 Controller 抽出的模拟器，接口与定时任务共用 |
| `lss/src/main/java/com/hjc/lss/controller/DemoController.java` | 改为委托 `DemoSimulator`，接口签名不变 |
| `.idea/dataSources/*` | IDEA 数据源配置（IDEA 自动生成，随工程保留） |
