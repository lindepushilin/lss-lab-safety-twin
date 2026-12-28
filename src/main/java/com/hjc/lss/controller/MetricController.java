package com.hjc.lss.controller;

import com.hjc.lss.common.api.Result;
import com.hjc.lss.domain.dto.MetricBindCmd;
import com.hjc.lss.domain.entity.Metric;
import com.hjc.lss.domain.vo.MetricCurveVO;
import com.hjc.lss.security.RequirePermission;
import com.hjc.lss.service.DashboardService;
import com.hjc.lss.service.DeviceService;
import com.hjc.lss.service.TwinService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 测点接口（FR-M01-003、FR-M03-001、FR-M04-002）。
 *
 * <p>“测点”是系统里最细的粒度：规则、告警、曲线、孪生定位全部挂在测点上，
 * 所以坐标绑定（{@code /bind}）也放在这里——绑定时校验坐标必须是 0—1 的归一化值，
 * 这样换楼层平面图不用改测点数据（SRS 5.3 {@code TwinService.bindPoint}）。</p>
 */
@RestController
@RequestMapping("/api/metric")
public class MetricController {

    private final DeviceService deviceService;
    private final TwinService twinService;
    private final DashboardService dashboardService;

    public MetricController(DeviceService deviceService, TwinService twinService,
                            DashboardService dashboardService) {
        this.deviceService = deviceService;
        this.twinService = twinService;
        this.dashboardService = dashboardService;
    }

    /** 测点详情 */
    @GetMapping("/{metricId}")
    @RequirePermission("metric:read")
    public Result<Metric> detail(@PathVariable Long metricId) {
        return Result.ok(deviceService.getMetric(metricId));
    }

    /** 绑定测点在平面图上的归一化坐标（0—1） */
    @PostMapping("/bind")
    @RequirePermission("device:write")
    public Result<Void> bind(@RequestBody @Valid MetricBindCmd cmd) {
        twinService.bindPoint(cmd.metricId(), cmd.coordX(), cmd.coordY());
        return Result.ok();
    }

    /**
     * 测点历史曲线。
     *
     * @param minutes     时间跨度，默认 120 分钟（近 2 小时）
     * @param granularity 粒度，raw 原始 / 1m 降采样（24 小时）
     */
    @GetMapping("/{metricId}/curve")
    @RequirePermission("metric:read")
    public Result<MetricCurveVO> curve(@PathVariable Long metricId,
                                       @RequestParam(defaultValue = "120") int minutes,
                                       @RequestParam(defaultValue = "raw") String granularity) {
        return Result.ok(dashboardService.curve(metricId, minutes, granularity));
    }
}
