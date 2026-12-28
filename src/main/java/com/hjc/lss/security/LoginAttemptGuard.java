package com.hjc.lss.security;

import com.hjc.lss.common.api.ErrorCode;
import com.hjc.lss.common.exception.BizException;
import com.hjc.lss.config.LssProperties;
import java.time.LocalDateTime;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.stereotype.Component;

/**
 * 登录失败计数与锁定（SRS 4.2（3）：连续 5 次失败锁定 10 分钟）。
 *
 * <p>计数放在进程内 Map：单实例部署够用，且锁定是短时状态，重启丢失影响可接受。
 * 若后续做多实例，把同样的语义换成 Redis 的 {@code INCR + EXPIRE} 即可，
 * 对外暴露的方法签名不变。</p>
 */
@Component
public class LoginAttemptGuard {

    /** 账号 → 失败次数与解锁时间 */
    private final Map<String, Attempt> attempts = new ConcurrentHashMap<>();
    private final LssProperties props;

    public LoginAttemptGuard(LssProperties props) {
        this.props = props;
    }

    /** 登录前检查：处于锁定期直接抛出剩余时间 */
    public void ensureNotLocked(String username) {
        Attempt attempt = attempts.get(username);
        if (attempt != null && attempt.lockUntil != null && attempt.lockUntil.isAfter(LocalDateTime.now())) {
            long minutes = java.time.Duration.between(LocalDateTime.now(), attempt.lockUntil).toMinutes() + 1;
            throw new BizException(ErrorCode.ACCOUNT_LOCKED, "账号已锁定，请 " + minutes + " 分钟后再试");
        }
    }

    /**
     * 记录一次失败。
     *
     * @return 剩余可试次数；达到上限时本方法直接抛出锁定异常
     */
    public int onFailure(String username) {
        Attempt attempt = attempts.computeIfAbsent(username, k -> new Attempt());
        attempt.fails++;
        if (attempt.fails >= props.getAuth().maxFailCount()) {
            attempt.lockUntil = LocalDateTime.now().plusMinutes(props.getAuth().lockMinutes());
            attempt.fails = 0;
            throw new BizException(ErrorCode.ACCOUNT_LOCKED, "连续失败次数过多，账号已锁定 "
                    + props.getAuth().lockMinutes() + " 分钟");
        }
        return props.getAuth().maxFailCount() - attempt.fails;
    }

    /** 登录成功后清零，避免“错 4 次后成功登录仍被下次失败直接锁定” */
    public void onSuccess(String username) {
        attempts.remove(username);
    }

    private static class Attempt {
        private int fails;
        private LocalDateTime lockUntil;
    }
}
