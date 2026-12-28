package com.hjc.lss.service;

import com.hjc.lss.domain.dto.RuleSaveCmd;
import com.hjc.lss.domain.entity.Rule;
import java.util.List;

/**
 * 阈值规则服务（FR-M01-004）。
 *
 * <p>规则是“配置驱动”的核心：测点、阈值、持续时间、复合条件全部存在表里，
 * 新增一间实验室或一类传感器都不需要改代码（SRS 4.4（6））。</p>
 */
public interface RuleService {

    /** 保存规则，保存前校验表达式语法、变量名与同级重复 */
    Rule saveRule(RuleSaveCmd cmd);

    /**
     * 取某测点启用的规则（带 10 秒本地缓存）。
     *
     * <p>遥测每 5 秒到达一批，若每批都查库，30 个测点就是 6 QPS 的规则查询；
     * 规则是低频变更配置，缓存 10 秒既省查询又能在保存后快速生效。</p>
     */
    List<Rule> rulesOf(Long metricId);

    /** 规则管理页列表，按实验室过滤 */
    List<Rule> listByLab(Long labId);

    /** 启停规则 */
    void setEnabled(Long ruleId, boolean enabled);
}
