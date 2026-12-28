package com.hjc.lss.infrastructure.ws;

import com.hjc.lss.common.util.JsonUtils;
import com.hjc.lss.security.JwtService;
import com.hjc.lss.security.LoginUser;
import java.io.IOException;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.handler.TextWebSocketHandler;

/**
 * 孪生大屏推送通道（FR-M04-002 实时状态映射）。
 *
 * <p>连接地址 {@code /ws/twin?labId=1&token=xxx}：每个会话记住自己订阅的实验室，
 * 平台只向“订阅了该实验室”的会话推送增量快照，避免一块屏收全楼数据。</p>
 *
 * <p>没有权限的实验室在握手阶段就被拒绝（403），与页面访问口径一致
 * （UC-M04-002 异常流 1a：无权限的楼层不出现在选择器中）。</p>
 */
@Component
public class TwinWebSocketHandler extends TextWebSocketHandler {

    private static final Logger log = LoggerFactory.getLogger(TwinWebSocketHandler.class);

    /** sessionId → 订阅的实验室 ID */
    private final Map<String, Long> subscriptions = new ConcurrentHashMap<>();
    private final Map<String, WebSocketSession> sessions = new ConcurrentHashMap<>();
    private final JwtService jwtService;

    public TwinWebSocketHandler(JwtService jwtService) {
        this.jwtService = jwtService;
    }

    @Override
    public void afterConnectionEstablished(WebSocketSession session) {
        Map<String, String> params = parseQuery(session);
        LoginUser user = parseUser(params.get("token"));
        Long labId = parseLong(params.get("labId"));
        if (user == null || labId == null || !user.canSeeLab(labId)) {
            closeQuietly(session, CloseStatus.POLICY_VIOLATION);
            return;
        }
        sessions.put(session.getId(), session);
        subscriptions.put(session.getId(), labId);
        log.info("孪生通道接入 user={} labId={} 在线 {} 个", user.username(), labId, sessions.size());
    }

    @Override
    public void afterConnectionClosed(WebSocketSession session, CloseStatus status) {
        sessions.remove(session.getId());
        subscriptions.remove(session.getId());
    }

    /** 向订阅了指定实验室的所有会话推送快照 */
    public void push(Long labId, Object snapshot) {
        String payload = JsonUtils.toJson(Map.of("type", "TWIN", "ts", System.currentTimeMillis(), "data", snapshot));
        subscriptions.forEach((sessionId, subscribedLab) -> {
            if (!subscribedLab.equals(labId)) {
                return;
            }
            WebSocketSession session = sessions.get(sessionId);
            if (session == null || !session.isOpen()) {
                return;
            }
            try {
                synchronized (session) {
                    session.sendMessage(new TextMessage(payload));
                }
            } catch (IOException e) {
                log.warn("孪生推送失败 labId={}：{}", labId, e.getMessage());
                sessions.remove(sessionId);
                subscriptions.remove(sessionId);
            }
        });
    }

    private LoginUser parseUser(String token) {
        if (token == null) {
            return null;
        }
        try {
            return jwtService.parseAccessToken(token);
        } catch (RuntimeException e) {
            return null;
        }
    }

    private Map<String, String> parseQuery(WebSocketSession session) {
        Map<String, String> params = new ConcurrentHashMap<>();
        String query = session.getUri() == null ? null : session.getUri().getQuery();
        if (query == null || query.isBlank()) {
            return params;
        }
        for (String part : query.split("&")) {
            int idx = part.indexOf('=');
            if (idx > 0) {
                params.put(part.substring(0, idx), java.net.URLDecoder.decode(
                        part.substring(idx + 1), java.nio.charset.StandardCharsets.UTF_8));
            }
        }
        return params;
    }

    private Long parseLong(String value) {
        try {
            return value == null ? null : Long.valueOf(value);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private void closeQuietly(WebSocketSession session, CloseStatus status) {
        try {
            session.close(status);
        } catch (IOException ignored) {
            // 忽略关闭异常
        }
    }
}
