package com.hjc.lss.engine;

import static org.assertj.core.api.Assertions.assertThat;

import com.hjc.lss.domain.dto.AlarmDraft;
import com.hjc.lss.domain.dto.TelemetryBatch;
import com.hjc.lss.domain.entity.Metric;
import com.hjc.lss.domain.entity.Rule;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * 规则引擎测试（对应 SRS 附录 A 中 {@code AlarmEngine.evaluate} 的验收点）。
 *
 * <p>引擎被设计成纯函数，因此测试不需要 Spring 容器：直接构造测点与规则即可。
 * 这里重点验证两件容易出错的事：
 * <ul>
 *   <li><b>瞬时越限立即告警</b>：一级阈值（烟雾、气体、60 ℃）不要求持续时间；</li>
 *   <li><b>持续越限才告警</b>：{@code temp > 35 && duration >= 60} 在刚越限时不能报，
 *       第 60 秒之后才报——否则夏季开空调前会刷一片无意义告警。</li>
 * </ul></p>
 */
class AlarmEngineTest {

    private DurationTracker tracker;
    private AlarmEngine engine;
    private Metric tempMetric;

    @BeforeEach
    void setUp() {
        tracker = new DurationTracker();
        engine = new AlarmEngine(tracker);
        tempMetric = new Metric();
        tempMetric.setId(1L);
        tempMetric.setMetricCode("TH-01-temp");
        tempMetric.setName("温度");
        tempMetric.setUnit("℃");
        tempMetric.setRangeMin(BigDecimal.valueOf(-10));
        tempMetric.setRangeMax(BigDecimal.valueOf(100));
    }

    @Test
    @DisplayName("一级阈值：温度 65 ℃ 立即命中 temp > 60")
    void levelOneImmediate() {
        Rule rule = rule(1L, "temp > 60", 1, 0);
        List<AlarmDraft> drafts = engine.evaluate(sample("TH-01", "temp", 65.0), tempMetric, 1L,
                List.of(rule), Map.of(), LocalDateTime.now());

        assertThat(drafts).hasSize(1);
        AlarmDraft draft = drafts.get(0);
        assertThat(draft.level()).isEqualTo(1);
        assertThat(draft.threshold()).isEqualByComparingTo("60");
        assertThat(draft.reason()).contains("温度").contains("65");
    }

    @Test
    @DisplayName("正常值：温度 30 ℃ 不产生告警草稿")
    void normalValueNoAlarm() {
        Rule rule = rule(1L, "temp > 60", 1, 0);
        List<AlarmDraft> drafts = engine.evaluate(sample("TH-01", "temp", 30.0), tempMetric, 1L,
                List.of(rule), Map.of(), LocalDateTime.now());

        assertThat(drafts).isEmpty();
    }

    @Test
    @DisplayName("持续条件：temp > 35 && duration >= 60 在第 60 秒才成立")
    void durationCondition() {
        Rule rule = rule(2L, "temp > 35 && duration >= 60", 2, 0);
        LocalDateTime t0 = LocalDateTime.now();

        List<AlarmDraft> first = engine.evaluate(sample("TH-01", "temp", 40.0), tempMetric, 1L,
                List.of(rule), Map.of(), t0);
        assertThat(first).isEmpty();

        List<AlarmDraft> at30s = engine.evaluate(sample("TH-01", "temp", 40.0), tempMetric, 1L,
                List.of(rule), Map.of(), t0.plusSeconds(30));
        assertThat(at30s).isEmpty();

        List<AlarmDraft> after60s = engine.evaluate(sample("TH-01", "temp", 40.0), tempMetric, 1L,
                List.of(rule), Map.of(), t0.plusSeconds(61));
        assertThat(after60s).hasSize(1);
        assertThat(after60s.get(0).level()).isEqualTo(2);
    }

    @Test
    @DisplayName("回落到阈值以下：计时清零，不再产生告警")
    void resetWhenRecovered() {
        Rule rule = rule(2L, "temp > 35 && duration >= 60", 2, 0);
        LocalDateTime t0 = LocalDateTime.now();

        engine.evaluate(sample("TH-01", "temp", 40.0), tempMetric, 1L, List.of(rule), Map.of(), t0);
        engine.evaluate(sample("TH-01", "temp", 30.0), tempMetric, 1L, List.of(rule), Map.of(),
                t0.plusSeconds(10));
        List<AlarmDraft> drafts = engine.evaluate(sample("TH-01", "temp", 40.0), tempMetric, 1L,
                List.of(rule), Map.of(), t0.plusSeconds(20));

        assertThat(drafts).isEmpty();
    }

    @Test
    @DisplayName("非法表达式：跳过该规则而不是中断整条遥测链路")
    void illegalRuleSkipped() {
        Rule rule = rule(3L, "temp >> 60", 1, 0);
        List<AlarmDraft> drafts = engine.evaluate(sample("TH-01", "temp", 90.0), tempMetric, 1L,
                List.of(rule), Map.of(), LocalDateTime.now());

        assertThat(drafts).isEmpty();
    }

    @Test
    @DisplayName("表达式变量在一个实验室的变量表中取值，测点编码后缀即变量名")
    void suffixOfMetricCode() {
        assertThat(AlarmEngine.suffixOf("SM-01-smoke")).isEqualTo("smoke");
        assertThat(AlarmEngine.suffixOf("TH-01-temp")).isEqualTo("temp");
    }

    private Rule rule(Long id, String expression, int level, int durationSec) {
        Rule rule = new Rule();
        rule.setId(id);
        rule.setMetricId(1L);
        rule.setRuleType("THRESHOLD");
        rule.setExpression(expression);
        rule.setAlarmLevel(level);
        rule.setDurationSec(durationSec);
        rule.setEnabled(1);
        return rule;
    }

    private TelemetryBatch.MetricSample sample(String dev, String metric, double value) {
        return new TelemetryBatch.MetricSample(dev, metric, value, 0);
    }
}
