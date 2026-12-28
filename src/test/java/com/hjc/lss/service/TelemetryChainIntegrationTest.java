package com.hjc.lss.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.hjc.lss.common.api.PageResult;
import com.hjc.lss.domain.dto.TelemetryBatch;
import com.hjc.lss.domain.vo.AlarmVO;
import com.hjc.lss.domain.vo.IngestResult;
import com.hjc.lss.security.LoginUser;
import com.hjc.lss.security.UserContext;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

/**
 * 采集 → 规则 → 告警 全链路集成测试。
 *
 * <p>与其他单元测试不同，本测试加载真实的 Spring 容器与 H2 演示库，
 * 用<b>与 MQTT 相同的入口</b>（{@code TelemetryService.ingest}）注入烟雾越限数据，
 * 验证三件事：
 * <ol>
 *   <li>报文能被解析、校验并落库（accepted &gt; 0）；</li>
 *   <li>规则引擎命中 {@code smoke > 1.5}（单位 %obs/m），生成一级告警；</li>
 *   <li>5 分钟内重复命中按 BR-005 合并，不新增记录而是累加 repeat_count。</li>
 * </ol>
 * 这三条正好覆盖答辩时最常被问的“你的告警是真的算出来的吗”。</p>
 */
@SpringBootTest
@ActiveProfiles("demo")
class TelemetryChainIntegrationTest {

    @Autowired
    private TelemetryService telemetryService;

    @Autowired
    private AlarmService alarmService;

    @BeforeEach
    void login() {
        // 直接用管理员身份填充上下文，跳过 HTTP 层（验证码、JWT 已在其它用例覆盖）
        UserContext.set(new LoginUser(1L, "admin", "张明", "ROLE-01", "系统管理员",
                1, java.util.Set.of("*"), List.of()));
    }

    @AfterEach
    void clear() {
        UserContext.clear();
    }

    @Test
    @DisplayName("烟雾 2.4 %obs/m 越限：落库成功并生成一级告警，重复上报按 5 分钟窗口合并")
    void smokeShouldRaiseAndMerge() {
        long before = alarmService.page(1, 20, 1L, null, null).getTotal();

        IngestResult first = telemetryService.ingest(batch(9_000_001L, 2.4));
        assertThat(first.accepted()).isEqualTo(1);
        assertThat(first.rejected()).isZero();

        PageResult<AlarmVO> page = alarmService.page(1, 20, 1L, 1, 0);
        assertThat(page.getTotal()).isEqualTo(before + 1);
        AlarmVO alarm = page.getList().get(0);
        assertThat(alarm.level()).isEqualTo(1);
        assertThat(alarm.metricName()).contains("烟雾");
        assertThat(alarm.triggerValue()).isEqualByComparingTo("2.4");
        assertThat(alarm.thresholdValue()).isEqualByComparingTo("1.5");

        // 第二次同值上报：命中合并窗口，记录数不变、重复次数递增
        telemetryService.ingest(batch(9_000_002L, 2.4));
        PageResult<AlarmVO> afterMerge = alarmService.page(1, 20, 1L, 1, 0);
        assertThat(afterMerge.getTotal()).isEqualTo(before + 1);
        assertThat(afterMerge.getList().get(0).repeatCount()).isGreaterThanOrEqualTo(2);
    }

    @Test
    @DisplayName("正常烟雾值 0.35 %obs/m：不产生告警")
    void normalSmokeShouldNotRaise() {
        long before = alarmService.countOpen(1L);
        IngestResult result = telemetryService.ingest(batch(9_000_101L, 0.35));

        assertThat(result.accepted()).isEqualTo(1);
        assertThat(alarmService.countOpen(1L)).isEqualTo(before);
    }

    @Test
    @DisplayName("未登记网关：整批拒绝，不写库也不产生告警")
    void unknownGatewayRejected() {
        TelemetryBatch batch = new TelemetryBatch("GW-NOT-EXIST", Instant.now().getEpochSecond(),
                9_000_201L, List.of(new TelemetryBatch.MetricSample("SM-01", "smoke", 0.5, 0)));
        IngestResult result = telemetryService.ingest(batch);

        assertThat(result.accepted()).isZero();
        assertThat(result.reason()).contains("网关未登记");
    }

    /** 构造一批单测点报文：设备编号 SM-01、物理量 smoke */
    private TelemetryBatch batch(long seq, double smoke) {
        return new TelemetryBatch("GW-A301-01", Instant.now().getEpochSecond(), seq,
                List.of(new TelemetryBatch.MetricSample("SM-01", "smoke", smoke, 0)));
    }
}
