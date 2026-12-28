package com.hjc.lss.controller;

import com.hjc.lss.common.api.Result;
import com.hjc.lss.domain.dto.GatewayRegisterCmd;
import com.hjc.lss.domain.dto.GatewaySaveCmd;
import com.hjc.lss.domain.entity.Gateway;
import com.hjc.lss.domain.vo.GatewayRegisterVO;
import com.hjc.lss.security.RequirePermission;
import com.hjc.lss.service.DeviceService;
import com.hjc.lss.service.ShadowService;
import jakarta.validation.Valid;
import java.util.List;
import java.util.Map;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 网关接口（FR-M01-001 接入注册、FR-M01-005 设备影子）。
 *
 * <p>接入注册是<b>网关调平台</b>，不是人调平台，所以走 HMAC 签名而不是 JWT：
 * 网关出厂只预置密钥，签名里带时间戳与随机数，平台按“序列号 → 密钥”反查验签。
 * 这条接口在放行清单里（无 JWT），安全性由签名 + 时间窗（±5 分钟）+ nonce 去重保证。</p>
 */
@RestController
@RequestMapping("/api/gateway")
public class GatewayController {

    private final DeviceService deviceService;
    private final ShadowService shadowService;

    public GatewayController(DeviceService deviceService, ShadowService shadowService) {
        this.deviceService = deviceService;
        this.shadowService = shadowService;
    }

    /** 网关注册（UC-M01-001）：验签通过后返回 24 h 接入令牌与 Topic 前缀 */
    @PostMapping("/register")
    public Result<GatewayRegisterVO> register(@RequestBody @Valid GatewayRegisterCmd cmd) {
        return Result.ok(deviceService.registerGateway(cmd));
    }

    /** 新增/修改网关台账（管理员）：预置密钥以 AES 密文落库 */
    @PostMapping
    @RequirePermission("gateway:write")
    public Result<Gateway> save(@RequestBody @Valid GatewaySaveCmd cmd) {
        return Result.ok(deviceService.saveGateway(cmd));
    }

    /** 实验室下的网关列表，带在线状态与最后心跳时间 */
    @GetMapping("/list")
    @RequirePermission("gateway:read")
    public Result<List<Gateway>> list(@RequestParam(required = false) Long labId) {
        return Result.ok(deviceService.listGateways(labId));
    }

    /** 设备影子：在线状态 + 各测点最后已知值（离线时页面不退化为空白） */
    @GetMapping("/{gatewayId}/shadow")
    @RequirePermission("gateway:read")
    public Result<Map<String, Object>> shadow(@PathVariable Long gatewayId) {
        return Result.ok(shadowService.shadow(gatewayId));
    }
}
