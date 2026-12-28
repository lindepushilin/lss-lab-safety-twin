package com.hjc.lss.common.util;

import java.nio.charset.StandardCharsets;
import java.util.HexFormat;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/**
 * HMAC-SHA256 签名工具。
 *
 * <p>用于网关接入鉴权（BR-002）：
 * {@code sign = HMAC-SHA256(gwSn + ts + nonce, 预置密钥)}，平台用同一密钥重算并比对。
 * 采用“常量时间比较”避免时序侧信道攻击——普通 {@code equals} 会在第一个不同字节处返回，
 * 攻击者可通过响应时间差异逐字节猜测签名。</p>
 */
public final class HmacSigner {

    private static final String ALGORITHM = "HmacSHA256";

    private HmacSigner() {
    }

    /** 计算 HMAC-SHA256，返回小写十六进制字符串 */
    public static String sign(String secret, String content) {
        try {
            Mac mac = Mac.getInstance(ALGORITHM);
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), ALGORITHM));
            return HexFormat.of().formatHex(mac.doFinal(content.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            throw new IllegalStateException("HMAC 计算失败", e);
        }
    }

    /** 常量时间比较，防止通过响应时间推断签名 */
    public static boolean verify(String secret, String content, String sign) {
        if (sign == null) {
            return false;
        }
        String expected = sign(secret, content);
        return java.security.MessageDigest.isEqual(
                expected.getBytes(StandardCharsets.UTF_8),
                sign.toLowerCase().getBytes(StandardCharsets.UTF_8));
    }
}
