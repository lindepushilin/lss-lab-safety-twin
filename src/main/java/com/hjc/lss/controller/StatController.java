package com.hjc.lss.controller;

import com.hjc.lss.common.api.Result;
import com.hjc.lss.domain.vo.AlarmSummaryVO;
import com.hjc.lss.security.RequirePermission;
import com.hjc.lss.service.ReplayService;
import com.hjc.lss.service.StatService;
import java.time.LocalDateTime;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 统计与历史回放接口（FR-M05-001、FR-M04-004）。
 *
 * <p>时间参数统一用 {@code yyyy-MM-dd HH:mm:ss} 格式（与 Jackson 全局配置一致），
 * 便于大屏直接拼接 URL；缺省区间为“最近 7 天”，避免用户不填时扫全表。</p>
 */
@RestController
@RequestMapping("/api")
public class StatController {

    private final StatService statService;
    private final ReplayService replayService;

    public StatController(StatService statService, ReplayService replayService) {
        this.statService = statService;
        this.replayService = replayService;
    }

    /** 告警统计：总数、状态分布、等级分布、实验室分布与平均处置时长 */
    @GetMapping("/stat/alarm-summary")
    @RequirePermission("stat:read")
    public Result<AlarmSummaryVO> alarmSummary(
            @RequestParam(required = false) Long labId,
            @RequestParam(required = false)
            @DateTimeFormat(pattern = "yyyy-MM-dd HH:mm:ss") LocalDateTime from,
            @RequestParam(required = false)
            @DateTimeFormat(pattern = "yyyy-MM-dd HH:mm:ss") LocalDateTime to) {
        LocalDateTime end = to == null ? LocalDateTime.now() : to;
        LocalDateTime start = from == null ? end.minusDays(7) : from;
        return Result.ok(statService.alarmSummary(labId, start, end));
    }

    /** 历史回放：按步长把时间段切成帧，每帧含全部测点的当时值 */
    @GetMapping("/replay/timeline")
    @RequirePermission("twin:read")
    public Result<ReplayService.ReplayResult> timeline(
            @RequestParam Long labId,
            @RequestParam @DateTimeFormat(pattern = "yyyy-MM-dd HH:mm:ss") LocalDateTime from,
            @RequestParam @DateTimeFormat(pattern = "yyyy-MM-dd HH:mm:ss") LocalDateTime to,
            @RequestParam(defaultValue = "60") int step) {
        return Result.ok(replayService.timeline(labId, from, to, step));
    }
}
