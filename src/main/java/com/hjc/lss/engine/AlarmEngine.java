package com.hjc.lss.engine;

import com.hjc.lss.common.api.ErrorCode;
import com.hjc.lss.common.exception.BizException;
import com.hjc.lss.domain.dto.AlarmDraft;
import com.hjc.lss.domain.dto.TelemetryBatch;
import com.hjc.lss.domain.entity.Metric;
import com.hjc.lss.domain.entity.Rule;
import com.hjc.lss.domain.enums.AlarmLevel;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * 规则引擎（SRS 5.3 {@code RuleEngine.evaluate}）。
 *
 * <p>设计原则：<b>纯函数</b>——只依赖入参和 {@link DurationTracker} 的计时状态，
 * 不访问数据库、不发消息、不写日志以外的副作用，因此可以：
 * <ul>
 *   <li>用单元测试覆盖全部判定分支；</li>
 *   <li>拿历史遥测数据回放，验证规则调整是否合理（FR-M04-004 历史回放的判定基础）。</li>
 * </ul>
 *
 * <p>判定分两阶段，解决“表达式里既含数值条件又含 duration 条件”的自引用问题：
 * <ol>
 *   <li>先用 {@code duration = +∞} 求值，得到“数值条件是否成立”；</li>
 *   <li>数值成立才去 {@link DurationTracker} 取连续满足秒数，再用真实 duration 求完整表达式。</li>
 * </ol>
 * 这样 {@code temp > 35 && duration >= 60} 在温度刚越限时不会误判，在第 60 秒才命中。</p>
 */
@Component
public class AlarmEngine {

    private static final Logger log = LoggerFactory.getLogger(AlarmEngine.class);

    /** 表达式解析缓存：规则变更后按表达式文本自动失效，避免每 5 秒重复解析 */
    private final Map<Long, CachedRule> cache = new ConcurrentHashMap<>();

    private final DurationTracker durationTracker;

    public AlarmEngine(DurationTracker durationTracker) {
        this.durationTracker = durationTracker;
    }

    /**
     * 对一条采样值执行该测点的全部启用规则。
     *
     * @param sample   采样值（设备号 + 物理量 + 数值）
     * @param metric   测点定义（提供名称、单位、编码后缀与所属实验室）
     * @param labId    实验室 ID，写入告警草稿
     * @param rules    该测点启用的规则列表
     * @param labVars  同实验室其他测点的最新值，键为物理量后缀（temp/humi/smoke...），用于复合条件
     * @param sampleTs 采样时间（补传数据用报文时间，保证回放一致）
     * @return 命中的告警草稿；可能为空列表（正常情况），也可能多条（温度同时命中一级与二级）
     */
    public List<AlarmDraft> evaluate(TelemetryBatch.MetricSample sample, Metric metric, Long labId,
                                     List<Rule> rules, Map<String, Double> labVars, LocalDateTime sampleTs) {
        List<AlarmDraft> drafts = new ArrayList<>();
        if (rules == null || rules.isEmpty()) {
            return drafts;
        }

        // 变量表：当前测点的值覆盖同名变量，再补充公共别名 value
        Map<String, Double> vars = new HashMap<>(labVars == null ? Map.of() : labVars);
        String suffix = suffixOf(metric.getMetricCode());
        vars.put(suffix, sample.v());
        vars.put("value", sample.v());

        for (Rule rule : rules) {
            try {
                ExprNode node = compile(rule);

                // 阶段一：把 duration 视为无穷大，只判断“数值条件”
                boolean valueHit = node.eval(vars, Double.MAX_VALUE);
                long duration = durationTracker.secondsSatisfied(rule.getId(), metric.getId(), valueHit, sampleTs);
                if (duration < 0) {
                    continue;
                }

                // 阶段二：用真实 duration 求完整表达式
                if (!compositeMatch(node, vars, duration)) {
                    continue;
                }
                // 表达式未写 duration 条件时，退化使用规则表里的 duration_sec 兜底
                long required = requiredSeconds(rule, node);
                if (duration < required) {
                    continue;
                }

                AlarmDraft draft = new AlarmDraft(
                        metric.getId(), labId, rule.getId(), rule.getAlarmLevel(),
                        BigDecimal.valueOf(sample.v()).setScale(2, RoundingMode.HALF_UP),
                        thresholdOf(node),
                        buildReason(metric, sample.v(), rule, node));
                drafts.add(draft);
            } catch (IllegalArgumentException e) {
                // 表达式写错不应阻断整个遥测链路：记日志并跳过该条规则，由配置页面回显错误
                log.warn("规则 {} 表达式非法，已跳过：{}", rule.getId(), e.getMessage());
            }
        }
        return drafts;
    }

    /** 复合条件判定（SRS 5.3 {@code AlarmEngine.compositeMatch}） */
    public boolean compositeMatch(ExprNode node, Map<String, Double> vars, double duration) {
        return node.eval(vars, duration);
    }

    /**
     * 编译并缓存规则表达式。
     *
     * <p>缓存键是规则 ID，值为“表达式文本 + AST”；表达式被修改后文本不一致即重新解析。</p>
     */
    public ExprNode compile(Rule rule) {
        CachedRule cached = cache.get(rule.getId());
        if (cached != null && cached.expression.equals(rule.getExpression())) {
            return cached.node;
        }
        ExprNode node = RuleExpressionParser.parse(rule.getExpression());
        cache.put(rule.getId(), new CachedRule(rule.getExpression(), node));
        return node;
    }

    /** 保存规则时校验表达式：语法正确、变量名合法，避免把错误留到运行期 */
    public void validateExpression(String expression, java.util.Set<String> allowedVars) {
        ExprNode node = RuleExpressionParser.parse(expression);
        for (String var : node.variables()) {
            if (!allowedVars.contains(var)) {
                throw new BizException(ErrorCode.BAD_REQUEST,
                        "表达式中的变量“" + var + "”不是有效测点物理量");
            }
        }
    }

    /** 规则要求的连续满足秒数：表达式里有 duration 条件就用表达式的，否则用配置值 */
    private long requiredSeconds(Rule rule, ExprNode node) {
        return node.variables().contains("duration") ? 0 : (rule.getDurationSec() == null ? 0 : rule.getDurationSec());
    }

    /** 从 AST 中提取阈值快照：取第一个“非 duration”的比较常量 */
    public BigDecimal thresholdOf(ExprNode node) {
        BigDecimal[] holder = new BigDecimal[1];
        walk(node, holder);
        return holder[0];
    }

    private void walk(ExprNode node, BigDecimal[] holder) {
        if (holder[0] != null) {
            return;
        }
        if (node instanceof ExprNode.Compare compare) {
            if (!"duration".equals(compare.variable())) {
                holder[0] = BigDecimal.valueOf(compare.value()).setScale(2, RoundingMode.HALF_UP);
            }
        } else if (node instanceof ExprNode.And and) {
            walk(and.left(), holder);
            walk(and.right(), holder);
        } else if (node instanceof ExprNode.Or or) {
            walk(or.left(), holder);
            walk(or.right(), holder);
        } else if (node instanceof ExprNode.Not not) {
            walk(not.child(), holder);
        }
    }

    /** 生成通知正文里的一句话说明，例如“温度 65.00 ℃ 触发一级规则（temp > 60）” */
    private String buildReason(Metric metric, double value, Rule rule, ExprNode node) {
        String unit = metric.getUnit() == null ? "" : " " + metric.getUnit();
        return String.format("%s 实测 %.2f%s，触发%s规则（%s）", metric.getName(), value, unit,
                AlarmLevel.of(rule.getAlarmLevel()).getLabel(), rule.getExpression());
    }

    /** 测点编码最后一段即物理量后缀：TH-01-temp → temp */
    public static String suffixOf(String metricCode) {
        if (metricCode == null || !metricCode.contains("-")) {
            return metricCode;
        }
        return metricCode.substring(metricCode.lastIndexOf('-') + 1);
    }

    /** 表达式缓存项 */
    private record CachedRule(String expression, ExprNode node) {
    }
}
