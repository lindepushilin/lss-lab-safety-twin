package com.hjc.lss.controller;

import com.hjc.lss.common.api.Result;
import com.hjc.lss.domain.entity.Floor;
import com.hjc.lss.security.RequirePermission;
import com.hjc.lss.service.FloorService;
import java.util.List;
import java.util.Map;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/**
 * 楼层与平面图接口（FR-M04-001）。
 *
 * <p>平面图上传属于配置变更：文件大小与类型在 {@code application.yml} 里限制为
 * jpg/png ≤ 5 MB，落到 {@code lss.storage.root/plan/yyyyMM/} 下，
 * 数据库只存相对 URL，换服务器时迁移存储目录即可，不用改数据。</p>
 */
@RestController
@RequestMapping("/api/floor")
public class FloorController {

    private final FloorService floorService;

    public FloorController(FloorService floorService) {
        this.floorService = floorService;
    }

    /** 楼层列表（大屏楼层选择器） */
    @GetMapping("/list")
    @RequirePermission("twin:read")
    public Result<List<Floor>> list() {
        return Result.ok(floorService.listFloors());
    }

    /** 新增/修改楼层 */
    @PostMapping
    @RequirePermission("floor:write")
    public Result<Floor> save(@RequestBody Floor floor) {
        return Result.ok(floorService.save(floor));
    }

    /** 上传/替换平面图，返回可访问地址 */
    @PostMapping("/{floorId}/plan")
    @RequirePermission("floor:write")
    public Result<Map<String, String>> uploadPlan(@PathVariable Long floorId,
                                                  @RequestParam("file") MultipartFile file) {
        String url = floorService.uploadPlan(floorId, file);
        return Result.ok(Map.of("url", url));
    }
}
