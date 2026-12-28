package com.hjc.lss.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.hjc.lss.common.api.ErrorCode;
import com.hjc.lss.common.exception.BizException;
import com.hjc.lss.domain.dto.RuleSaveCmd;
import com.hjc.lss.domain.entity.Device;
import com.hjc.lss.domain.entity.Metric;
import com.hjc.lss.domain.entity.Rule;
import com.hjc.lss.domain.enums.DevType;
import com.hjc.lss.engine.AlarmEngine;
import com.hjc.lss.engine.DurationTracker;
import com.hjc.lss.mapper.DeviceMapper;
import com.hjc.lss.mapper.MetricMapper;
import com.hjc.lss.mapper.RuleMapper;
import com.hjc.lss.security.DataScopeGuard;
import com.hjc.lss.security.LoginUser;
import com.hjc.lss.security.UserContext;
import com.hjc.lss.service.AuditService;
import com.hjc.lss.service.RuleService;
import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;

/**
 * 规则服务实现（SRS 5.3 {@code RuleServiceImpl.saveRule}）。
 *
 * <p>保存时做三项校验，把错误挡在配置阶段，而不是等数据上报后才发现：
 * <ol>
 *   <li>表达式语法与变量名（变量必须是本系统支持的物理量或 value/duration）；</li>
 *   <li>同一测点同一等级不允许存在完全相同的表达式（避免重复告警）；</li>
 *   <li>等级 1/2/3 与持续时间必须与 BR-004 的分级口径至少不冲突（如一级不允许配 10 分钟延时）。</li>
 * </ol></p>
 */
@Service
public class RuleServiceImpl implements RuleService {

    /** 规则缓存有效期：10 秒 */
    private static final long CACHE_TTL_MILLIS = 10_000L;

    /** 所有合法的物理量变量，来自设备类型定义，避免规则里写错 “tmp” 这类变量名 */
    private static final Set<String> PHYSICAL_VARS = Arrays.stream(DevType.values())
            .flatMap(t -> Arrays.stream(t.getMetricSuffixes()))
            .collect(Collectors.toCollection(LinkedHashSet::new));

    private final RuleMapper ruleMapper;
    private final MetricMapper metricMapper;
    private final DeviceMapper deviceMapper;
    private final AlarmEngine alarmEngine;
    private final DurationTracker durationTracker;
    private final AuditService auditService;
    private final DataScopeGuard dataScopeGuard;

    private final Map<Long, CachedRules> cache = new ConcurrentHashMap<>();

    public RuleServiceImpl(RuleMapper ruleMapper, MetricMapper metricMapper, DeviceMapper deviceMapper,
                           AlarmEngine alarmEngine, DurationTracker durationTracker, AuditService auditService,
                           DataScopeGuard dataScopeGuard) {
        this.ruleMapper = ruleMapper;
        this.metricMapper = metricMapper;
        this.deviceMapper = deviceMapper;
        this.alarmEngine = alarmEngine;
        this.durationTracker = durationTracker;
        this.auditService = auditService;
        this.dataScopeGuard = dataScopeGuard;
    }

    @Override
    public Rule saveRule(RuleSaveCmd cmd) {
        LoginUser user = UserContext.require();
        Metric metric = metricMapper.selectById(cmd.metricId());
        if (metric == null) {
            throw new BizException(ErrorCode.METRIC_NOT_FOUND);
        }
        // 只能给“自己有权限的实验室”的测点配规则，防止跨室改阈值
        assertMetricAccess(metric);

        Set<String> allowed = new HashSet<>(PHYSICAL_VARS);
        allowed.add("value");
        allowed.add("duration");
        alarmEngine.validateExpression(cmd.expression(), allowed);

        // 一级告警要求即时通知，配长延时会让烟雾报警迟到，直接拒绝
        if (cmd.alarmLevel() == 1 && cmd.durationSec() != null && cmd.durationSec() > 30) {
            throw new BizException(ErrorCode.BAD_REQUEST, "一级告警的持续时间不能超过 30 秒");
        }

        Rule duplicate = ruleMapper.selectOne(new LambdaQueryWrapper<Rule>()
                .eq(Rule::getMetricId, cmd.metricId())
                .eq(Rule::getAlarmLevel, cmd.alarmLevel())
                .eq(Rule::getExpression, cmd.expression())
                .last("LIMIT 1"));
        if (duplicate != null) {
            throw new BizException(ErrorCode.BAD_REQUEST, "该测点已存在相同表达式与等级的规则");
        }

        Rule rule = new Rule();
        rule.setMetricId(cmd.metricId());
        rule.setRuleType(cmd.ruleType());
        rule.setExpression(cmd.expression());
        rule.setAlarmLevel(cmd.alarmLevel());
        rule.setDurationSec(cmd.durationSec() == null ? 0 : cmd.durationSec());
        rule.setSilenceSec(cmd.silenceSec() == null ? 300 : cmd.silenceSec());
        rule.setEnabled(cmd.enabled() == null ? 1 : cmd.enabled());
        rule.setCreatedBy(user.userId());
        rule.setCreatedAt(LocalDateTime.now());
        ruleMapper.insert(rule);

        // 规则变更后清缓存与计时，避免旧表达式继续命中
        cache.remove(cmd.metricId());
        durationTracker.reset(rule.getId(), cmd.metricId());
        auditService.recordAsync(user, "CONFIG_CHANGE", "rule:" + rule.getId(), "SUCCESS",
                "新增规则 " + cmd.expression() + "（" + cmd.alarmLevel() + " 级）");
        return rule;
    }

    @Override
    public List<Rule> rulesOf(Long metricId) {
        CachedRules cached = cache.get(metricId);
        long now = System.currentTimeMillis();
        if (cached != null && now - cached.loadedAt < CACHE_TTL_MILLIS) {
            return cached.rules;
        }
        List<Rule> rules = ruleMapper.selectList(new LambdaQueryWrapper<Rule>()
                .eq(Rule::getMetricId, metricId)
                .eq(Rule::getEnabled, 1)
                .orderByAsc(Rule::getAlarmLevel));
        cache.put(metricId, new CachedRules(rules, now));
        return rules;
    }

    @Override
    public List<Rule> listByLab(Long labId) {
        if (labId != null) {
            dataScopeGuard.assertLab(labId);
        }
        List<Long> visible = dataScopeGuard.visibleLabs();
        // 通过设备反查该实验室的测点，再取规则；演示规模下三次查询可接受
        List<Long> deviceIds = deviceMapper.selectList(new LambdaQueryWrapper<Device>()
                        .eq(labId != null, Device::getLabId, labId)
                        .in(visible != null, Device::getLabId, visible))
                .stream().map(Device::getId).toList();
        if (deviceIds.isEmpty()) {
            return List.of();
        }
        List<Long> metricIds = metricMapper.selectList(new LambdaQueryWrapper<Metric>()
                        .in(Metric::getDevId, deviceIds))
                .stream().map(Metric::getId).toList();
        if (metricIds.isEmpty()) {
            return List.of();
        }
        return ruleMapper.selectList(new LambdaQueryWrapper<Rule>()
                .in(Rule::getMetricId, metricIds).orderByAsc(Rule::getMetricId));
    }

    @Override
    public void setEnabled(Long ruleId, boolean enabled) {
        LoginUser user = UserContext.require();
        Rule rule = ruleMapper.selectById(ruleId);
        if (rule == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "规则不存在");
        }
        Metric ruleMetric = metricMapper.selectById(rule.getMetricId());
        if (ruleMetric != null) {
            assertMetricAccess(ruleMetric);
        }
        Rule update = new Rule();
        update.setId(ruleId);
        update.setEnabled(enabled ? 1 : 0);
        ruleMapper.updateById(update);
        cache.remove(rule.getMetricId());
        durationTracker.reset(ruleId, rule.getMetricId());
        auditService.recordAsync(user, "CONFIG_CHANGE", "rule:" + ruleId, "SUCCESS",
                enabled ? "启用规则" : "停用规则");
    }

    /** 按测点反查实验室并校验数据权限；测点找不到所属设备时按无权限处理 */
    private void assertMetricAccess(Metric metric) {
        Device device = deviceMapper.selectById(metric.getDevId());
        dataScopeGuard.assertLab(device == null ? null : device.getLabId());
    }

    private record CachedRules(List<Rule> rules, long loadedAt) {
    }
}
