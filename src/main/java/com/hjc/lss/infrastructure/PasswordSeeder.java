package com.hjc.lss.infrastructure;

import com.hjc.lss.common.util.AesCipher;
import com.hjc.lss.domain.entity.Gateway;
import com.hjc.lss.domain.entity.SysUser;
import com.hjc.lss.mapper.GatewayMapper;
import com.hjc.lss.mapper.SysUserMapper;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

/**
 * 演示数据加密初始化器。
 *
 * <p>为什么需要它：{@code db/data-h2.sql} 里为了可读性把口令、手机号、网关密钥写成
 * {@code PLAINTEXT:xxx}，而业务代码只认 bcrypt 密文与 AES 密文。与其在 SQL 里写死
 * 一段密文（每次换密钥就要改 SQL），不如启动时统一转换一次——同一份 SQL 在 H2 与
 * MySQL 上都能用，也便于答辩时讲解“口令不明文存储”。</p>
 *
 * <p>幂等性：只处理带 {@code PLAINTEXT:} 前缀的记录，转完就写回密文，
 * 所以重复启动不会二次加密（二次加密会导致口令再也对不上）。</p>
 */
@Component
public class PasswordSeeder implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(PasswordSeeder.class);

    private final SysUserMapper userMapper;
    private final GatewayMapper gatewayMapper;
    private final PasswordEncoder passwordEncoder;
    private final AesCipher aesCipher;

    public PasswordSeeder(SysUserMapper userMapper, GatewayMapper gatewayMapper,
                          PasswordEncoder passwordEncoder, AesCipher aesCipher) {
        this.userMapper = userMapper;
        this.gatewayMapper = gatewayMapper;
        this.passwordEncoder = passwordEncoder;
        this.aesCipher = aesCipher;
    }

    @Override
    public void run(ApplicationArguments args) {
        encryptUsers();
        encryptGateways();
    }

    /** 用户口令 → bcrypt；手机号 → AES */
    private void encryptUsers() {
        List<SysUser> users = userMapper.selectList(null);
        int count = 0;
        for (SysUser user : users) {
            boolean changed = false;
            if (isPlain(user.getPassword())) {
                user.setPassword(passwordEncoder.encode(strip(user.getPassword())));
                changed = true;
            }
            if (isPlain(user.getPhone())) {
                user.setPhone(aesCipher.encrypt(strip(user.getPhone())));
                changed = true;
            }
            if (changed) {
                userMapper.updateById(user);
                count++;
            }
        }
        if (count > 0) {
            log.info("已加密初始化 {} 个账号的口令/手机号（bcrypt + AES-256）", count);
        }
    }

    /** 网关预置密钥 → AES（网关注册时用明文密钥做 HMAC 签名，平台侧只存密文） */
    private void encryptGateways() {
        List<Gateway> gateways = gatewayMapper.selectList(null);
        int count = 0;
        for (Gateway gateway : gateways) {
            if (isPlain(gateway.getSecretCipher())) {
                gateway.setSecretCipher(aesCipher.encrypt(strip(gateway.getSecretCipher())));
                gatewayMapper.updateById(gateway);
                count++;
            }
        }
        if (count > 0) {
            log.info("已加密初始化 {} 个网关的预置密钥", count);
        }
    }

    private boolean isPlain(String value) {
        return value != null && value.startsWith(AesCipher.PLAINTEXT_PREFIX);
    }

    private String strip(String value) {
        return value.substring(AesCipher.PLAINTEXT_PREFIX.length());
    }
}
