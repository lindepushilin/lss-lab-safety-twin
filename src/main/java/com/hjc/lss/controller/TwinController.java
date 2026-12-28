package com.hjc.lss.controller;

import com.hjc.lss.common.api.Result;
import com.hjc.lss.domain.vo.TwinSnapshotVO;
import com.hjc.lss.security.RequirePermission;
import com.hjc.lss.service.TwinService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 数字孪生接口（FR-M04-001～FR-M04-003）。
 *
 * <p>实时数据走 WebSocket（{@code /ws/twin?labId=&token=}）推送，本控制器只负责
 * “首屏快照”与“手动操作”：首屏用 HTTP 拿一次完整快照，之后靠推送增量刷新；
 * 告警定位（highlight）需要服务端算出目标点位，所以也放在这里。</p>
 *
 * <p>为什么首屏不直接等 WebSocket：WebSocket 握手 + 首帧推送有 200—500 ms 延迟，
 * 大屏冷启动时先用 HTTP 快照渲染出来，再用推送覆盖，避免白屏。</p>
 */
@RestController
@RequestMapping("/api/twin")
public class TwinController {

    private final TwinService twinService;

    public TwinController(TwinService twinService) {
        this.twinService = twinService;
    }

    /** 首屏渲染快照（与 WebSocket 首帧同源） */
    @GetMapping("/{labId}/render")
    @RequirePermission("twin:read")
    public Result<TwinSnapshotVO> render(@PathVariable Long labId) {
        return Result.ok(twinService.render(labId));
    }

    /** 当前快照（轮询兜底：WebSocket 被代理禁用时使用） */
    @GetMapping("/{labId}/snapshot")
    @RequirePermission("twin:read")
    public Result<TwinSnapshotVO> snapshot(@PathVariable Long labId) {
        return Result.ok(twinService.snapshot(labId));
    }

    /** 主动推送一次快照，用于配置变更后让大屏立即刷新 */
    @PostMapping("/{labId}/push")
    @RequirePermission("twin:read")
    public Result<Void> push(@PathVariable Long labId) {
        twinService.pushSnapshot(labId);
        return Result.ok();
    }

    /** 告警空间定位：在模型上高亮该告警对应点位 */
    @PostMapping("/highlight")
    @RequirePermission("twin:read")
    public Result<Void> highlight(@RequestParam Long labId, @RequestParam Long alarmId) {
        twinService.highlight(labId, alarmId);
        return Result.ok();
    }
}
