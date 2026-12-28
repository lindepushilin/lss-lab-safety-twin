package com.hjc.lss.infrastructure.telemetry;

import static org.assertj.core.api.Assertions.assertThat;

import com.hjc.lss.config.LssProperties;
import com.hjc.lss.domain.entity.Metric;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * 遥测校验清洗测试（FR-M02-002、BR-003）。
 *
 * <p>三条规则的“处置动作”不同，测试必须分别断言：
 * <ul>
 *   <li>时间戳偏差过大 → <b>不入库</b>（accepted=false）；</li>
 *   <li>越量程 → <b>入库但标 q=1</b>，不参与告警；</li>
 *   <li>跳变过大 → 同样标 q=1，用于压制传感器尖刺。</li>
 * </ul></p>
 */
class TelemetryValidatorTest {

    private TelemetryValidator validator;
    private Metric metric;

    @BeforeEach
    void setUp() {
        LssProperties props = new LssProperties();
        props.setTelemetry(new LssProperties.Telemetry("h2", "", "", "", 30, 1, 300, 0.30));
        validator = new TelemetryValidator(props);

        metric = new Metric();
        metric.setId(1L);
        metric.setMetricCode("TH-01-temp");
        metric.setRangeMin(BigDecimal.valueOf(0));
        metric.setRangeMax(BigDecimal.valueOf(100));
    }

    @Test
    @DisplayName("正常值：入库且质量位为 0")
    void acceptNormal() {
        LocalDateTime now = LocalDateTime.now();
        TelemetryValidator.ValidationResult result =
                validator.check(metric, 24.5, 0, now, now, null);

        assertThat(result.accepted()).isTrue();
        assertThat(result.quality()).isZero();
        assertThat(result.suspect()).isFalse();
    }

    @Test
    @DisplayName("时间戳偏差超过 5 分钟：拒绝入库（补传超出容差的报文按过期处理）")
    void rejectExpired() {
        LocalDateTime now = LocalDateTime.now();
        TelemetryValidator.ValidationResult result =
                validator.check(metric, 24.5, 0, now.minusMinutes(6), now, null);

        assertThat(result.accepted()).isFalse();
        assertThat(result.reason()).contains("过期");
    }

    @Test
    @DisplayName("越量程：仍入库但标记 q=1，页面画灰点且不参与告警")
    void suspectOutOfRange() {
        LocalDateTime now = LocalDateTime.now();
        TelemetryValidator.ValidationResult result =
                validator.check(metric, 150.0, 0, now, now, null);

        assertThat(result.accepted()).isTrue();
        assertThat(result.quality()).isEqualTo(1);
        assertThat(result.reason()).contains("量程");
    }

    @Test
    @DisplayName("跳变超过量程 30%：标记可疑，抑制传感器接触不良产生的尖刺")
    void suspectJump() {
        LocalDateTime now = LocalDateTime.now();
        TelemetryValidator.ValidationResult result =
                validator.check(metric, 80.0, 0, now, now, BigDecimal.valueOf(20.0));

        assertThat(result.accepted()).isTrue();
        assertThat(result.quality()).isEqualTo(1);
        assertThat(result.reason()).contains("跳变");
    }

    @Test
    @DisplayName("网关已判越量程：平台直接沿用 q=1，不重复计算")
    void trustGatewayQualityFlag() {
        LocalDateTime now = LocalDateTime.now();
        TelemetryValidator.ValidationResult result =
                validator.check(metric, 30.0, 1, now, now, null);

        assertThat(result.accepted()).isTrue();
        assertThat(result.quality()).isEqualTo(1);
    }
}
