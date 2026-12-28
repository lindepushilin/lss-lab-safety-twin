package com.hjc.lss.infrastructure.ws;

import com.hjc.lss.common.util.JsonUtils;
import com.hjc.lss.security.JwtService;
import java.io.IOException;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.handler.TextWebSocketHandler;

/**
 * 告警推送通道（FR-M03-004：大屏 1 s 内高亮；FR-M04-003：点位闪烁）。
 *
 * <p>所有在线大屏都订阅本通道，告警一旦落库就广播一条消息。消息体统一为
 * {@code {"type":"ALARM","ts":...,"data":{...}}}，前端按 type 分发处理。</p>
 *
 * <p>并发注意：{@link WebSocketSession} 的发送不是线程安全的，多个定时任务同时推送会抛
 * {@code TEXT_PARTIAL_WRITING}，因此发送时对 session 加锁。</p>
 */
@Component
public class AlarmWebSocketHandler extends TextWebSocketHandler {

    private static final Logger log = LoggerFactory.getLogger(AlarmWebSocketHandler.class);

    private final Set<WebSocketSession> sessions = ConcurrentHashMap.newKeySet();
    private final JwtService jwtService;

    public AlarmWebSocketHandler(JwtService jwtService) {
        this.jwtService = jwtService;
    }

    @Override
    public void afterConnectionEstablished(WebSocketSession session) {
        // 浏览器 WebSocket 不能自定义请求头，令牌通过 ?token= 传入，握手后校验
        String query = session.getUri() == null ? "" : session.getUri().getQuery();
        if (!validToken(query)) {
            closeQuietly(session, CloseStatus.POLICY_VIOLATION);
            return;
        }
        sessions.add(session);
        log.info("大屏告警通道接入，当前在线 {} 个", sessions.size());
    }

    @Override
    public void afterConnectionClosed(WebSocketSession session, CloseStatus status) {
        sessions.remove(session);
    }

    /** 广播告警事件，任何异常都不能影响主链路（告警已经落库，推送失败只记日志） */
    public void broadcast(String type, Object data) {
        if (sessions.isEmpty()) {
            return;
        }
        String payload = JsonUtils.toJson(Map.of("type", type, "ts", System.currentTimeMillis(), "data", data));
        for (WebSocketSession session : sessions) {
            try {
                synchronized (session) {
                    if (session.isOpen()) {
                        session.sendMessage(new TextMessage(payload));
                    }
                }
            } catch (IOException e) {
                log.warn("告警推送失败 sessionId={}：{}", session.getId(), e.getMessage());
                sessions.remove(session);
            }
        }
    }

    private boolean validToken(String query) {
        if (query == null) {
            return false;
        }
        for (String part : query.split("&")) {
            if (part.startsWith("token=")) {
                try {
                    jwtService.parseAccessToken(java.net.URLDecoder.decode(
                            part.substring(6), java.nio.charset.StandardCharsets.UTF_8));
                    return true;
                } catch (RuntimeException e) {
                    return false;
                }
            }
        }
        return false;
    }

    private void closeQuietly(WebSocketSession session, CloseStatus status) {
        try {
            session.close(status);
        } catch (IOException ignored) {
            // 关闭失败无需处理
        }
    }
}
