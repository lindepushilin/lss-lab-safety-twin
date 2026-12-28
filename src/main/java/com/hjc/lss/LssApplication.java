    package com.hjc.lss;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * 实验室安全监测与数字孪生预警系统（LSS）启动类。
 *
 * <p>工程分层（SRS 2.4（2）强制约束，只允许自上而下调用）：
 * <pre>
 *   controller      对外暴露 REST 接口，只做参数校验与结果包装，不写业务判断
 *   service         业务规则、事务边界、跨模块编排（BR-xxx 规则的实现位置）
 *   mapper          单表持久化（MyBatis-Plus）
 *   domain          实体、枚举、DTO、VO，不含框架逻辑
 *   infrastructure  MQTT、时序库、WebSocket、通知渠道、文件存储等技术适配
 * </pre>
 *
 * <p>{@code @EnableScheduling} 用于告警超时升级、网关离线判定、遥测数据清理三个定时任务；
 * {@code @EnableAsync} 用于通知发送与审计落库，避免阻塞遥测入库主链路。</p>
 */
@SpringBootApplication
@EnableScheduling
@EnableAsync
@ConfigurationPropertiesScan("com.hjc.lss.config")
@MapperScan("com.hjc.lss.mapper")
public class LssApplication {

    public static void main(String[] args) {
        SpringApplication.run(LssApplication.class, args);
    }
}
