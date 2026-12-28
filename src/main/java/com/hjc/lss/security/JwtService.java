package com.hjc.lss.security;

import com.hjc.lss.common.api.ErrorCode;
import com.hjc.lss.common.exception.BizException;
import com.hjc.lss.config.LssProperties;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Arrays;
import java.util.Date;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import javax.crypto.SecretKey;
import org.springframework.stereotype.Component;

/**
 * JWT 签发与解析（SRS 4.2（3））。
 *
 * <p>令牌内只放“渲染与鉴权必需”的信息（用户 ID、姓名、角色、权限码、可见实验室），
 * 不放手机号等敏感数据。访问令牌 2 小时，刷新令牌 7 天，两者用 {@code typ} 声明区分，
 * 防止把刷新令牌直接当访问令牌使用。</p>
 */
@Component
public class JwtService {

    private final SecretKey key;
    private final LssProperties props;

    public JwtService(LssProperties props) {
        this.props = props;
        // HS256 要求密钥 ≥ 256 bit，构造时就会校验，避免弱密钥上线
        this.key = Keys.hmacShaKeyFor(props.getJwt().secret().getBytes(StandardCharsets.UTF_8));
    }

    /** 签发访问令牌 */
    public String createAccessToken(LoginUser user) {
        return build(user, "access", props.getJwt().accessTtlMinutes() * 60_000L);
    }

    /** 签发刷新令牌（只带 userId/username，权限变化时重新签发） */
    public String createRefreshToken(LoginUser user) {
        return build(user, "refresh", props.getJwt().refreshTtlDays() * 24L * 3600_000L);
    }

    private String build(LoginUser user, String type, long ttlMillis) {
        Date now = new Date();
        return Jwts.builder()
                .subject(user.username())
                .claim("typ", type)
                .claim("uid", user.userId())
                .claim("name", user.realName())
                .claim("roleCode", user.roleCode())
                .claim("roleName", user.roleName())
                .claim("roleLevel", user.roleLevel())
                .claim("perms", String.join(",", user.perms()))
                .claim("labs", user.labIds())
                .issuedAt(now)
                .expiration(new Date(now.getTime() + ttlMillis))
                .signWith(key)
                .compact();
    }

    /** 解析访问令牌；签名错误、过期、类型不符统一抛 401 */
    public LoginUser parseAccessToken(String token) {
        Claims claims = parse(token);
        if (!"access".equals(claims.get("typ", String.class))) {
            throw new BizException(ErrorCode.TOKEN_INVALID);
        }
        return toLoginUser(claims);
    }

    /** 解析刷新令牌，返回其中的用户 ID */
    public Long parseRefreshToken(String token) {
        Claims claims = parse(token);
        if (!"refresh".equals(claims.get("typ", String.class))) {
            throw new BizException(ErrorCode.TOKEN_INVALID);
        }
        return claims.get("uid", Long.class);
    }

    private Claims parse(String token) {
        try {
            return Jwts.parser().verifyWith(key).build().parseSignedClaims(token).getPayload();
        } catch (JwtException | IllegalArgumentException e) {
            throw new BizException(ErrorCode.TOKEN_INVALID);
        }
    }

    private LoginUser toLoginUser(Claims claims) {
        Set<String> perms = Arrays.stream(claims.get("perms", String.class).split(","))
                .filter(s -> !s.isBlank())
                .collect(Collectors.toCollection(LinkedHashSet::new));
        @SuppressWarnings("unchecked")
        List<Long> labs = ((List<Number>) claims.get("labs", List.class)).stream()
                .map(Number::longValue)
                .toList();
        return new LoginUser(claims.get("uid", Long.class), claims.getSubject(),
                claims.get("name", String.class), claims.get("roleCode", String.class),
                claims.get("roleName", String.class), claims.get("roleLevel", Integer.class),
                perms, labs);
    }

    /** 令牌到期时间，用于返回给前端做静默刷新 */
    public LocalDateTime expireAt(String token) {
        Date exp = parse(token).getExpiration();
        return LocalDateTime.ofInstant(exp.toInstant(), ZoneId.systemDefault());
    }

    /**
     * 签发网关接入令牌（SRS 4.2（1）：有效期 24 h，可被管理员吊销）。
     *
     * <p>与用户令牌共用签名密钥但 {@code typ=gateway}，两者不能互换使用：
     * 网关令牌只能连 MQTT，用户令牌只能调 Web 接口。</p>
     */
    public String createGatewayToken(String gwSn) {
        Date now = new Date();
        return Jwts.builder()
                .subject(gwSn)
                .claim("typ", "gateway")
                .claim("sn", gwSn)
                .issuedAt(now)
                .expiration(new Date(now.getTime() + 24L * 3600_000L))
                .signWith(key)
                .compact();
    }

    /** 校验网关令牌，返回网关序列号；非法或过期抛 401 */
    public String parseGatewayToken(String token) {
        Claims claims = parse(token);
        if (!"gateway".equals(claims.get("typ", String.class))) {
            throw new BizException(ErrorCode.TOKEN_INVALID);
        }
        return claims.get("sn", String.class);
    }

    /** 网关令牌到期时间 */
    public LocalDateTime gatewayTokenExpireAt(String token) {
        return expireAt(token);
    }
}
