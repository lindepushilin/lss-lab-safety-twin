package com.hjc.lss.engine;

import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * 规则表达式的抽象语法树（AST）。
 *
 * <p>为什么自己写解析器而不引入 Drools/SpEL：
 * <ul>
 *   <li>规则语法只有“比较 + 与或非”，引入规则引擎属于过度设计；</li>
 *   <li>AST 结构简单，可单元测试、可回放历史数据（SRS 5.3 要求 {@code RuleEngine} 为纯函数）；</li>
 *   <li>不求值任意 Java 代码，天然避免表达式注入。</li>
 * </ul>
 *
 * <p>支持的写法示例：{@code temp > 35 && duration >= 60}、{@code smoke > 1.5 || gas > 25}、
 * {@code !(door > 0)}。</p>
 */
public sealed interface ExprNode permits ExprNode.And, ExprNode.Or, ExprNode.Not, ExprNode.Compare {

    /**
     * 求值。
     *
     * @param vars     变量表：测点物理量（temp/smoke/gas...）与当前值 value
     * @param duration 条件已连续满足的秒数
     * @return 是否命中
     */
    boolean eval(Map<String, Double> vars, double duration);

    /** 表达式引用的变量名，用于保存规则时校验拼写错误 */
    Set<String> variables();

    /** 逻辑与 */
    record And(ExprNode left, ExprNode right) implements ExprNode {
        @Override
        public boolean eval(Map<String, Double> vars, double duration) {
            // 短路求值：左边不成立就不算右边，减少无谓计算
            return left.eval(vars, duration) && right.eval(vars, duration);
        }

        @Override
        public Set<String> variables() {
            Set<String> set = new HashSet<>(left.variables());
            set.addAll(right.variables());
            return set;
        }
    }

    /** 逻辑或 */
    record Or(ExprNode left, ExprNode right) implements ExprNode {
        @Override
        public boolean eval(Map<String, Double> vars, double duration) {
            return left.eval(vars, duration) || right.eval(vars, duration);
        }

        @Override
        public Set<String> variables() {
            Set<String> set = new HashSet<>(left.variables());
            set.addAll(right.variables());
            return set;
        }
    }

    /** 逻辑非 */
    record Not(ExprNode child) implements ExprNode {
        @Override
        public boolean eval(Map<String, Double> vars, double duration) {
            return !child.eval(vars, duration);
        }

        @Override
        public Set<String> variables() {
            return child.variables();
        }
    }

    /**
     * 比较节点：变量 与 常量 的比较。
     *
     * <p>解析时统一归一化为“变量在左、常量在右”，例如 {@code 60 < temp} 会转成 {@code temp > 60}，
     * 求值逻辑因此只需处理一种形式。</p>
     */
    record Compare(String variable, String op, double value) implements ExprNode {

        @Override
        public boolean eval(Map<String, Double> vars, double duration) {
            // duration 是引擎注入的虚拟变量，不来自测点
            Double actual = "duration".equals(variable) ? duration : vars.get(variable);
            if (actual == null) {
                // 变量缺失（如其他实验室的测点未上报）：本次不命中，绝不误报
                return false;
            }
            return switch (op) {
                case ">" -> actual > value;
                case ">=" -> actual >= value;
                case "<" -> actual < value;
                case "<=" -> actual <= value;
                case "==" -> Math.abs(actual - value) < 1e-9;
                case "!=" -> Math.abs(actual - value) >= 1e-9;
                default -> false;
            };
        }

        @Override
        public Set<String> variables() {
            Set<String> set = new HashSet<>();
            set.add(variable);
            return set;
        }
    }
}
