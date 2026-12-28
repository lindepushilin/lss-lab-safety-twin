package com.hjc.lss.controller;

import com.hjc.lss.common.api.Result;
import com.hjc.lss.domain.dto.RuleSaveCmd;
import com.hjc.lss.domain.entity.Rule;
import com.hjc.lss.security.RequirePermission;
import com.hjc.lss.service.RuleService;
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
 * 规则配置接口（FR-M01-004）。
 *
 * <p>规则表达式采用受限语法（{@code temp > 60 && duration >= 60}），
 * 只允许“变量 + 比较符 + 常量 + &&/||/!”：既能表达 SRS 里的复合条件，
 * 又不会像脚本引擎那样带来注入与任意执行风险（见 {@code RuleExpressionParser}）。
 * 保存时即做语法与变量名校验，坏规则进不了库，避免运行时批量报错。</p>
 */
@RestController
@RequestMapping("/api/rule")
public class RuleController {

    private final RuleService ruleService;

    public RuleController(RuleService ruleService) {
        this.ruleService = ruleService;
    }

    /** 某实验室的规则列表（含停用规则） */
    @GetMapping
    @RequirePermission("rule:read")
    public Result<List<Rule>> list(@RequestParam Long labId) {
        return Result.ok(ruleService.listByLab(labId));
    }

    /** 保存规则：校验表达式语法、变量是否属于该测点、同测点同等级是否重复 */
    @PostMapping
    @RequirePermission("rule:write")
    public Result<Rule> save(@RequestBody @Valid RuleSaveCmd cmd) {
        return Result.ok(ruleService.saveRule(cmd));
    }

    /** 启停规则：停用后保留配置但不参与判定，便于临时消缺 */
    @PostMapping("/{ruleId}/enabled")
    @RequirePermission("rule:write")
    public Result<Void> setEnabled(@PathVariable Long ruleId, @RequestParam boolean enabled) {
        ruleService.setEnabled(ruleId, enabled);
        return Result.ok();
    }
}
