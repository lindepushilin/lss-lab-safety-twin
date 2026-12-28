package com.hjc.lss.controller;

import com.hjc.lss.common.api.Result;
import com.hjc.lss.domain.vo.LabRiskVO;
import com.hjc.lss.domain.vo.MetricCurveVO;
import com.hjc.lss.domain.vo.MetricLatestVO;
import com.hjc.lss.security.RequirePermission;
import com.hjc.lss.service.AlarmService;
import com.hjc.lss.service.DashboardService;
import com.hjc.lss.service.LabRiskService;
import java.util.List;
import java.util.Map;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 实时看板接口（FR-M03-001）。
 *
 * <p>看板是“高频读”页面：前端每 5 s 轮询一次 {@code /latest}，
 * 因此该接口只读内存里的最新值缓存，不查时序库；曲线走 {@code /curve}，
 * 由用户切换测点时按需请求，避免一次刷出几十条曲线把数据库打满。</p>
 */
@RestController
@RequestMapping("/api/dashboard")
public class DashboardController {

    private final DashboardService dashboardService;
    private final AlarmService alarmService;
    private final LabRiskService labRiskService;

    public DashboardController(DashboardService dashboardService, AlarmService alarmService,
                               LabRiskService labRiskService) {
        this.dashboardService = dashboardService;
        this.alarmService = alarmService;
        this.labRiskService = labRiskService;
    }

    /** 测点当前值 + 状态灯等级；labId 为空时返回当前用户可见的全部实验室 */
    @GetMapping("/latest")
    @RequirePermission("dashboard:read")
    public Result<List<MetricLatestVO>> latest(@RequestParam(required = false) Long labId) {
        return Result.ok(dashboardService.latest(labId));
    }

    /** 顶部横幅：未关闭告警数 */
    @GetMapping("/open-count")
    @RequirePermission("dashboard:read")
    public Result<Map<String, Long>> openCount(@RequestParam(required = false) Long labId) {
        return Result.ok(Map.of("open", alarmService.countOpen(labId)));
    }

    /** 单测点历史曲线 */
    @GetMapping("/curve")
    @RequirePermission("dashboard:read")
    public Result<MetricCurveVO> curve(@RequestParam Long metricId,
                                       @RequestParam(defaultValue = "120") int minutes,
                                       @RequestParam(defaultValue = "raw") String granularity) {
        return Result.ok(dashboardService.curve(metricId, minutes, granularity));
    }

    /**
     * 实验室风险概览：用实时数据重算每间实验室的动态风险分。
     *
     * <p>与 {@code /latest} 同属看板高频读接口，前端 5 s 轮询一次；
     * 内部只做 4 条查询 + 内存聚合，不逐实验室循环查库。</p>
     */
    @GetMapping("/lab-risk")
    @RequirePermission("dashboard:read")
    public Result<List<LabRiskVO>> labRisk() {
        return Result.ok(labRiskService.summary());
    }
}
