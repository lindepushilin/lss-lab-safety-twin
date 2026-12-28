package com.hjc.lss.controller;

import com.hjc.lss.common.api.ErrorCode;
import com.hjc.lss.common.api.Result;
import com.hjc.lss.domain.vo.IngestResult;
import com.hjc.lss.domain.vo.InjectResultVO;
import com.hjc.lss.domain.vo.InjectSpecVO;
import com.hjc.lss.infrastructure.telemetry.LatestValueStore;
import com.hjc.lss.service.DemoSimulator;
import com.hjc.lss.service.ShadowService;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 演示用网关模拟器（仅演示/本地 profile 使用，见 {@code application-demo.yml} / {@code application-local.yml}）。
 *
 * <p>为什么需要它：答辩现场不可能带 4 类传感器和 2 台网关。本控制器把请求转给
 * {@link DemoSimulator}，由它构造网关上报报文并走<b>与 MQTT 完全相同的接入链路</b>
 * （{@code TelemetryService.ingest}），因此演示出来的告警、曲线、孪生高亮都是真实业务逻辑的结果，
 * 不是前端假数据。</p>
 *
 * <p>四个演练场景对应 SRS 里的验收用例：normal / smoke / temp / gas / door。
 * 关闭方式：{@code lss.demo.enabled=false}（生产配置里已关闭）。</p>
 */
@RestController
@RequestMapping("/api")
public class DemoController {

    private final DemoSimulator demoSimulator;
    private final ShadowService shadowService;
    private final JdbcTemplate jdbcTemplate;
    private final LatestValueStore latestValueStore;
    private final boolean enabled;

    public DemoController(DemoSimulator demoSimulator, ShadowService shadowService,
                          JdbcTemplate jdbcTemplate, LatestValueStore latestValueStore,
                          @Value("${lss.demo.enabled:true}") boolean enabled) {
        this.demoSimulator = demoSimulator;
        this.shadowService = shadowService;
        this.jdbcTemplate = jdbcTemplate;
        this.latestValueStore = latestValueStore;
        this.enabled = enabled;
    }

    /** 健康检查：前端登录页用它判断后端是否就绪 */
    @GetMapping("/ping")
    public Result<Map<String, Object>> ping() {
        return Result.ok(Map.of("status", "UP", "time", Instant.now().toString(), "demo", enabled));
    }

    /**
     * 模拟一批上报。
     *
     * @param labId 实验室；为空时取第一个有网关的实验室
     * @param scene 场景：normal / smoke / temp / gas / door
     */
    @PostMapping("/demo/simulate")
    public Result<IngestResult> simulate(@RequestParam(required = false) Long labId,
                                         @RequestParam(defaultValue = "normal") String scene) {
        if (!enabled) {
            return Result.ok(new IngestResult(0, 0, 0, "演示模拟器已关闭"));
        }
        return Result.ok(demoSimulator.simulate(labId, scene));
    }

    /** 模拟网关心跳，用于演示“离线 → 恢复” */
    @PostMapping("/demo/heartbeat")
    public Result<Void> heartbeat(@RequestParam String gwSn) {
        shadowService.refresh(gwSn);
        return Result.ok();
    }

    /**
     * 注入规格：某实验室全部测点的量程、分级阈值、当前值、质量位、保持剩余时间。
     *
     * <p>前端「测点级手动注入」面板靠它渲染：滑块范围取量程（越界会被判可疑），
     * 轨道刻度取分级阈值（滑到哪会触发几级一目了然），
     * 并顺带下发跳变比、断线秒数、脉冲周期三个全局参数做越限预判。</p>
     */
    @GetMapping("/demo/metric-spec")
    public Result<InjectSpecVO> metricSpec(@RequestParam(required = false) Long labId) {
        return Result.ok(demoSimulator.spec(labId));
    }

    /**
     * 按测点注入（演练台剧本 + 手动注入共用）。
     *
     * <p>请求体形如：</p>
     * <pre>
     * {"labId":1,"values":{"1":62.5,"4":31.0},"quality":{"2":1},"holdSeconds":60}
     * </pre>
     * <ul>
     *   <li>{@code values}：测点 ID → 注入值，没点名的测点回落到正常基线；</li>
     *   <li>{@code quality}：测点 ID → 质量位（1 表示可疑），比旧的单个 {@code badMetricId}
     *       更灵活，能同时演示“两个测点数据不可信”；</li>
     *   <li>{@code holdSeconds}：保持秒数。&gt;0 时这批值在到期前不会被 10 秒脉冲冲掉，
     *       于是带 duration 条件的规则（门磁 30 s、温度二级 60 s、湿度二级 300 s）才可能触发。</li>
     * </ul>
     *
     * <p>回执里带「本次新增告警数」与新增告警 ID，操作者不用再切到告警中心数一遍。</p>
     */
    @PostMapping("/demo/inject")
    public Result<InjectResultVO> inject(@RequestBody InjectRequest req) {
        if (!enabled) {
            return Result.ok(emptyResult("演示模拟器已关闭"));
        }
        Long labId = resolveLab(req.labId());
        if (labId == null) {
            return Result.ok(emptyResult("没有可用实验室"));
        }
        Map<Long, Double> values = toLongDoubleMap(req.values());
        Map<Long, Integer> quality = toLongIntMap(req.quality());
        int holdSeconds = req.holdSeconds() == null ? 0 : Math.max(0, req.holdSeconds());

        List<Long> before = openAlarmIds(labId);
        IngestResult ingest = demoSimulator.inject(labId, values, quality, req.badMetricId(), holdSeconds);
        List<Long> after = openAlarmIds(labId);
        List<Long> added = diff(after, before);
        return Result.ok(new InjectResultVO(ingest, added.size(), before.size(), after.size(),
                added, demoSimulator.heldMetricIds(labId), holdSeconds,
                note(ingest, added.size(), holdSeconds)));
    }

    /**
     * 释放保持并立刻回一次基线。
     *
     * <p>{@code metricIds} 为空表示释放该实验室全部测点。释放后马上注入一次正常值，
     * 所以前端点完「恢复基线」立刻就能看到数值回落，不必等下一轮脉冲。</p>
     */
    @PostMapping("/demo/release")
    public Result<InjectResultVO> release(@RequestBody ReleaseRequest req) {
        if (!enabled) {
            return Result.ok(emptyResult("演示模拟器已关闭"));
        }
        Long labId = resolveLab(req.labId());
        if (labId == null) {
            return Result.ok(emptyResult("没有可用实验室"));
        }
        List<Long> before = openAlarmIds(labId);
        IngestResult ingest = demoSimulator.release(labId, req.metricIds());
        List<Long> after = openAlarmIds(labId);
        return Result.ok(new InjectResultVO(ingest, diff(after, before).size(),
                before.size(), after.size(), diff(after, before),
                demoSimulator.heldMetricIds(labId), 0,
                "已恢复正常基线" + (req.metricIds() == null || req.metricIds().isEmpty()
                        ? "（全部测点）" : "（" + req.metricIds().size() + " 个测点）")
                        + "；已产生的告警不会自动关单，需人工复核"));
    }

    /**
     * 一键复位：清掉本轮演练产生的数据，回到“开演前”。
     *
     * <p>只清<b>未关闭告警</b>与<b>当天产生的告警</b>，以及演示遥测、最新值缓存与保持注入；
     * 近 7 天的历史归档（status=2 且非当天）原样保留，否则一复位就把告警中心
     * 的历史记录和统计报表全删了，反而看不出“闭环”。</p>
     */
    @PostMapping("/demo/reset")
    public Result<Map<String, Object>> reset() {
        if (!enabled) {
            return Result.ok(Map.of("alarmDeleted", 0, "note", "演示模拟器已关闭"));
        }
        int handle = 0, alarm = 0, telemetry;
        try {
            handle = jdbcTemplate.update(
                    "DELETE FROM t_alarm_handle WHERE alarm_id IN "
                            + "(SELECT id FROM t_alarm WHERE status <> 2 OR alarm_time >= CURRENT_DATE)");
            alarm = jdbcTemplate.update(
                    "DELETE FROM t_alarm WHERE status <> 2 OR alarm_time >= CURRENT_DATE");
            telemetry = jdbcTemplate.update("DELETE FROM t_telemetry");
        } catch (RuntimeException e) {
            return Result.fail(ErrorCode.INTERNAL_ERROR, "复位失败：" + e.getMessage());
        }
        latestValueStore.clear();
        demoSimulator.clearHolds(null);
        return Result.ok(Map.of(
                "handleDeleted", handle,
                "alarmDeleted", alarm,
                "telemetryDeleted", telemetry,
                "note", "已清空本轮告警、遥测与保持注入，历史归档保留"));
    }

    /* ==================== 内部工具 ==================== */

    private Long resolveLab(Long labId) {
        return labId != null ? labId : demoSimulator.firstLabId();
    }

    /** 该实验室当前未关闭告警的 ID（待确认 + 处置中），按 ID 升序 */
    private List<Long> openAlarmIds(Long labId) {
        return jdbcTemplate.queryForList(
                "SELECT id FROM t_alarm WHERE lab_id = ? AND status <> 2 ORDER BY id",
                Long.class, labId);
    }

    /** after 里有、before 里没有的（即本次新产生的告警） */
    private static List<Long> diff(List<Long> after, List<Long> before) {
        List<Long> out = new ArrayList<>();
        for (Long id : after) {
            if (!before.contains(id)) {
                out.add(id);
            }
        }
        return out;
    }

    private static Map<Long, Double> toLongDoubleMap(Map<String, Double> raw) {
        Map<Long, Double> out = new HashMap<>();
        if (raw == null) {
            return out;
        }
        raw.forEach((k, v) -> {
            try {
                out.put(Long.valueOf(k), v == null ? 0.0 : v);
            } catch (NumberFormatException ignore) {
                // 非数字键直接跳过，不让一条脏参数毁掉整次演练
            }
        });
        return out;
    }

    private static Map<Long, Integer> toLongIntMap(Map<String, Integer> raw) {
        Map<Long, Integer> out = new HashMap<>();
        if (raw == null) {
            return out;
        }
        raw.forEach((k, v) -> {
            try {
                out.put(Long.valueOf(k), v == null ? 1 : v);
            } catch (NumberFormatException ignore) {
                // 同上
            }
        });
        return out;
    }

    private static String note(IngestResult ingest, int added, int holdSeconds) {
        StringBuilder sb = new StringBuilder();
        sb.append("受理 ").append(ingest.accepted()).append(" 条，拒绝 ").append(ingest.rejected()).append(" 条");
        if (added > 0) {
            sb.append("，新产生 ").append(added).append(" 条告警");
        } else {
            sb.append("，未触发新告警");
            if (ingest.reason() != null) {
                sb.append("（").append(ingest.reason()).append("）");
            } else {
                sb.append("（可能是未达阈值、持续条件未满，或质量位为可疑不参与判定）");
            }
        }
        if (holdSeconds > 0) {
            sb.append("；该值将保持 ").append(holdSeconds).append(" 秒，到期自动回落");
        }
        return sb.toString();
    }

    private static InjectResultVO emptyResult(String note) {
        return new InjectResultVO(IngestResult.empty(), 0, 0, 0, List.of(), List.of(), 0, note);
    }

    /** 注入请求体 */
    public record InjectRequest(Long labId, Map<String, Double> values, Long badMetricId,
                                Map<String, Integer> quality, Integer holdSeconds) {
    }

    /** 释放请求体：metricIds 为空表示全部 */
    public record ReleaseRequest(Long labId, List<Long> metricIds) {
    }
}
