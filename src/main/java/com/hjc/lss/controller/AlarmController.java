package com.hjc.lss.controller;

import com.hjc.lss.common.api.PageResult;
import com.hjc.lss.common.api.Result;
import com.hjc.lss.domain.dto.AlarmHandleCmd;
import com.hjc.lss.domain.entity.Alarm;
import com.hjc.lss.domain.vo.AlarmVO;
import com.hjc.lss.security.RequirePermission;
import com.hjc.lss.service.AlarmHandleService;
import com.hjc.lss.service.AlarmService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 告警中心接口（FR-M03-002～FR-M03-006）。
 *
 * <p>处置闭环由两个接口组成：先 {@code /confirm}（待确认 → 处置中），
 * 再 {@code /close}（处置中 → 已关闭）。分两步而不是一步，是为了让“谁先看到、谁去处理”
 * 这两个时间点在记录里都可追溯，也是超时升级（BR-006）取数的依据。</p>
 */
@RestController
@RequestMapping("/api/alarm")
public class AlarmController {

    private final AlarmService alarmService;
    private final AlarmHandleService alarmHandleService;

    public AlarmController(AlarmService alarmService, AlarmHandleService alarmHandleService) {
        this.alarmService = alarmService;
        this.alarmHandleService = alarmHandleService;
    }

    /** 告警分页：支持等级、状态与实验室筛选；默认按触发时间倒序 */
    @GetMapping("/page")
    @RequirePermission("alarm:read")
    public Result<PageResult<AlarmVO>> page(@RequestParam(defaultValue = "1") int pageNo,
                                            @RequestParam(defaultValue = "20") int pageSize,
                                            @RequestParam(required = false) Long labId,
                                            @RequestParam(required = false) Integer level,
                                            @RequestParam(required = false) Integer status) {
        return Result.ok(alarmService.page(pageNo, pageSize, labId, level, status));
    }

    /** 告警详情（含阈值快照与处置结论，用于弹窗与追责） */
    @GetMapping("/{alarmId}")
    @RequirePermission("alarm:read")
    public Result<AlarmVO> detail(@PathVariable Long alarmId) {
        return Result.ok(alarmService.detail(alarmId));
    }

    /** 确认告警：记录确认人，进入“处置中” */
    @PostMapping("/{alarmId}/confirm")
    @RequirePermission("alarm:handle")
    public Result<Void> confirm(@PathVariable Long alarmId) {
        alarmHandleService.confirm(alarmId);
        return Result.ok();
    }

    /** 关闭告警：填写处置结果与说明，可附现场照片 URL */
    @PostMapping("/close")
    @RequirePermission("alarm:handle")
    public Result<Alarm> close(@RequestBody @Valid AlarmHandleCmd cmd) {
        return Result.ok(alarmHandleService.close(cmd));
    }
}
