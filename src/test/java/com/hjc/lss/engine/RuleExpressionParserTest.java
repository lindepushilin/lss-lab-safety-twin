package com.hjc.lss.engine;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * 规则表达式解析与求值测试。
 *
 * <p>覆盖三类风险点：
 * <ol>
 *   <li>基本比较与逻辑组合的语义（{@code &&} 优先于 {@code ||}）；</li>
 *   <li>{@code duration} 伪变量的求值——它是“持续时间条件”，不是实时测点；</li>
 *   <li>非法表达式必须在校验阶段抛出可读异常，而不是运行期出现莫名其妙的告警。</li>
 * </ol>
 */
class RuleExpressionParserTest {

    @Test
    @DisplayName("简单阈值表达式：变量取自测点物理量后缀")
    void parseSimpleCompare() {
        ExprNode node = RuleExpressionParser.parse("temp > 60");

        assertThat(node.variables()).containsExactly("temp");
        assertThat(node.eval(Map.of("temp", 65.0), 0)).isTrue();
        assertThat(node.eval(Map.of("temp", 60.0), 0)).isFalse();
    }

    @Test
    @DisplayName("复合条件：数值越限且持续 60 秒以上才成立")
    void parseDurationCondition() {
        ExprNode node = RuleExpressionParser.parse("temp > 35 && duration >= 60");
        Map<String, Double> vars = Map.of("temp", 40.0);

        assertThat(node.eval(vars, 30)).isFalse();
        assertThat(node.eval(vars, 60)).isTrue();
        assertThat(node.variables()).containsExactlyInAnyOrder("temp", "duration");
    }

    @Test
    @DisplayName("逻辑组合：烟雾或可燃气体任一越限")
    void parseOrExpression() {
        ExprNode node = RuleExpressionParser.parse("smoke > 1.5 || gas > 25");

        assertThat(node.eval(Map.of("smoke", 0.02, "gas", 40.0), 0)).isTrue();
        assertThat(node.eval(Map.of("smoke", 0.02, "gas", 5.0), 0)).isFalse();
    }

    @Test
    @DisplayName("非法表达式：缺少比较符或存在多余符号时抛出 IllegalArgumentException")
    void rejectIllegalExpression() {
        assertThatThrownBy(() -> RuleExpressionParser.parse("temp 60"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> RuleExpressionParser.parse("temp > 60 > 70"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> RuleExpressionParser.parse(""))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
