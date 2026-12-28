package com.hjc.lss.config;

import com.hjc.lss.infrastructure.ws.AlarmWebSocketHandler;
import com.hjc.lss.infrastructure.ws.TwinWebSocketHandler;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.socket.config.annotation.EnableWebSocket;
import org.springframework.web.socket.config.annotation.WebSocketConfigurer;
import org.springframework.web.socket.config.annotation.WebSocketHandlerRegistry;

/**
 * WebSocket 配置（FR-M03-004 大屏实时告警、FR-M04-002 孪生状态推送）。
 *
 * <p>两个端点各司其职：
 * <ul>
 *   <li>{@code /ws/alarm}：告警事件广播，所有在线大屏接收，实现“1 s 内闪烁”；</li>
 *   <li>{@code /ws/twin?labId=1}：指定实验室的测点快照增量推送，避免每块大屏收全量数据。</li>
 * </ul>
 *
 * <p>鉴权说明：浏览器 WebSocket API 无法自定义请求头，因此令牌通过查询参数
 * {@code ?token=xxx} 传入，由 handler 在握手后校验（见两个 Handler 的 afterConnectionEstablished）。</p>
 */
@Configuration
@EnableWebSocket
public class WebSocketConfig implements WebSocketConfigurer {

    private final AlarmWebSocketHandler alarmHandler;
    private final TwinWebSocketHandler twinHandler;

    public WebSocketConfig(AlarmWebSocketHandler alarmHandler, TwinWebSocketHandler twinHandler) {
        this.alarmHandler = alarmHandler;
        this.twinHandler = twinHandler;
    }

    @Override
    public void registerWebSocketHandlers(WebSocketHandlerRegistry registry) {
        registry.addHandler(alarmHandler, "/ws/alarm").setAllowedOriginPatterns("*");
        registry.addHandler(twinHandler, "/ws/twin").setAllowedOriginPatterns("*");
    }
}
