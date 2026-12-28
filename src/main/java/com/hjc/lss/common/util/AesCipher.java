package com.hjc.lss.common.util;

import com.hjc.lss.config.LssProperties;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.Base64;
import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.stereotype.Component;

/**
 * AES-256 加解密组件。
 *
 * <p>应用场景：手机号、网关预置密钥的落库加密（SRS 4.2（5）要求 AES-256）。
 * 算法选择 <b>AES/GCM/NoPadding</b>：GCM 自带完整性校验，密文被篡改时解密会直接失败，
 * 比 CBC 更适合“存了就不该被改”的敏感字段。</p>
 *
 * <p>密文格式：{@code Base64(12 字节随机 IV + 密文 + 16 字节认证标签)}。
 * 每次加密都使用新的随机 IV，因此相同明文两次加密的结果不同，防止密文比对。</p>
 */
@Component
public class AesCipher {

    /** 演示数据的明文前缀：启动时由 PasswordSeeder 识别并加密回写 */
    public static final String PLAINTEXT_PREFIX = "PLAINTEXT:";

    private static final String TRANSFORMATION = "AES/GCM/NoPadding";
    private static final int IV_LENGTH = 12;
    private static final int TAG_BITS = 128;

    private final SecretKeySpec key;
    private final SecureRandom random = new SecureRandom();

    public AesCipher(LssProperties properties) {
        byte[] keyBytes = Base64.getDecoder().decode(properties.getCrypto().aesKey());
        if (keyBytes.length != 32) {
            throw new IllegalStateException("lss.crypto.aes-key 必须是 32 字节（AES-256）的 Base64 编码");
        }
        this.key = new SecretKeySpec(keyBytes, "AES");
    }

    /** 加密并返回 Base64 字符串；空值原样返回，方便“可选字段”处理 */
    public String encrypt(String plain) {
        if (plain == null || plain.isEmpty()) {
            return plain;
        }
        try {
            byte[] iv = new byte[IV_LENGTH];
            random.nextBytes(iv);
            Cipher cipher = Cipher.getInstance(TRANSFORMATION);
            cipher.init(Cipher.ENCRYPT_MODE, key, new GCMParameterSpec(TAG_BITS, iv));
            byte[] cipherText = cipher.doFinal(plain.getBytes(StandardCharsets.UTF_8));

            byte[] out = new byte[iv.length + cipherText.length];
            System.arraycopy(iv, 0, out, 0, iv.length);
            System.arraycopy(cipherText, 0, out, iv.length, cipherText.length);
            return Base64.getEncoder().encodeToString(out);
        } catch (Exception e) {
            throw new IllegalStateException("AES 加密失败", e);
        }
    }

    /**
     * 解密；解密失败返回 null。
     *
     * <p>之所以不抛异常：历史数据可能是旧密钥加密的，单个字段解密失败不应导致整页 500，
     * 调用方按 null 做脱敏展示即可。</p>
     */
    public String decrypt(String cipherBase64) {
        if (cipherBase64 == null || cipherBase64.isEmpty()) {
            return null;
        }
        if (cipherBase64.startsWith(PLAINTEXT_PREFIX)) {
            return cipherBase64.substring(PLAINTEXT_PREFIX.length());
        }
        try {
            byte[] all = Base64.getDecoder().decode(cipherBase64);
            byte[] iv = new byte[IV_LENGTH];
            System.arraycopy(all, 0, iv, 0, IV_LENGTH);
            Cipher cipher = Cipher.getInstance(TRANSFORMATION);
            cipher.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(TAG_BITS, iv));
            byte[] plain = cipher.doFinal(all, IV_LENGTH, all.length - IV_LENGTH);
            return new String(plain, StandardCharsets.UTF_8);
        } catch (Exception e) {
            return null;
        }
    }
}
