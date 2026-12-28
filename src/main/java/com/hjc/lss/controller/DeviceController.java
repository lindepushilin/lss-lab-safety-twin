package com.hjc.lss.controller;

import com.hjc.lss.common.api.PageResult;
import com.hjc.lss.common.api.Result;
import com.hjc.lss.domain.dto.DeviceSaveCmd;
import com.hjc.lss.domain.dto.MetricSaveCmd;
import com.hjc.lss.domain.entity.Device;
import com.hjc.lss.domain.entity.Metric;
import com.hjc.lss.domain.vo.DeviceTreeVO;
import com.hjc.lss.security.RequirePermission;
import com.hjc.lss.service.DeviceService;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 设备与测点台账接口（FR-M01-002、FR-M01-003，SRS 表 5-1）。
 *
 * <p>权限划分：读（device:read）交给巡检员及以上，写（device:write）只给管理员；
 * 新增设备时按 {@code DevType} 的默认测点自动建档（如温度设备自动建 temp 测点），
 * 避免“建了设备忘了建测点”导致数据被丢弃。</p>
 */
@RestController
@RequestMapping("/api/device")
public class DeviceController {

    private final DeviceService deviceService;

    public DeviceController(DeviceService deviceService) {
        this.deviceService = deviceService;
    }

    /** 设备分页列表 */
    @GetMapping("/page")
    @RequirePermission("device:read")
    public Result<PageResult<Device>> page(@RequestParam(defaultValue = "1") int pageNo,
                                           @RequestParam(defaultValue = "20") int pageSize,
                                           @RequestParam(required = false) Long labId,
                                           @RequestParam(required = false) String keyword) {
        return Result.ok(deviceService.pageDevices(pageNo, pageSize, labId, keyword));
    }

    /** 新增/修改设备 */
    @PostMapping
    @RequirePermission("device:write")
    public Result<Device> save(@RequestBody @Valid DeviceSaveCmd cmd) {
        return Result.ok(deviceService.saveDevice(cmd));
    }

    /** 新增/修改测点（含归一化平面坐标，供孪生定位） */
    @PostMapping("/metric")
    @RequirePermission("device:write")
    public Result<Metric> saveMetric(@RequestBody @Valid MetricSaveCmd cmd) {
        return Result.ok(deviceService.saveMetric(cmd));
    }

    /** 网关 → 设备 → 测点三级树，供管理端左侧导航 */
    @GetMapping("/tree")
    @RequirePermission("device:read")
    public Result<List<DeviceTreeVO>> tree(@RequestParam(required = false) Long labId) {
        return Result.ok(deviceService.tree(labId));
    }

    /** 指定设备下的测点列表 */
    @GetMapping("/{deviceId}/metrics")
    @RequirePermission("device:read")
    public Result<List<Metric>> metrics(@PathVariable Long deviceId) {
        return Result.ok(deviceService.listMetrics(deviceId));
    }
}
