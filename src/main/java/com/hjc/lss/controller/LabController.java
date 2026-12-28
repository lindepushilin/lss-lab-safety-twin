package com.hjc.lss.controller;

import com.hjc.lss.common.api.Result;
import com.hjc.lss.domain.entity.Lab;
import com.hjc.lss.service.LabService;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 实验室接口。
 *
 * <p>只提供列表：实验室的新增与修改属于基建配置，本版本由管理员在数据库/初始化脚本中维护，
 * 不开放给页面改动（少一个入口就少一条越权路径）。</p>
 */
@RestController
@RequestMapping("/api/lab")
public class LabController {

    private final LabService labService;

    public LabController(LabService labService) {
        this.labService = labService;
    }

    /** 当前用户可见的实验室列表（已按数据权限过滤） */
    @GetMapping("/list")
    public Result<List<Lab>> list() {
        return Result.ok(labService.list());
    }
}
