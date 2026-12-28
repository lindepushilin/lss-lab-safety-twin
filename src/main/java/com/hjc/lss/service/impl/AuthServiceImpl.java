package com.hjc.lss.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.hjc.lss.common.api.ErrorCode;
import com.hjc.lss.common.exception.BizException;
import com.hjc.lss.domain.dto.LoginCmd;
import com.hjc.lss.domain.entity.SysRole;
import com.hjc.lss.domain.entity.SysUser;
import com.hjc.lss.domain.entity.SysUserLab;
import com.hjc.lss.domain.vo.TokenVO;
import com.hjc.lss.mapper.SysRoleMapper;
import com.hjc.lss.mapper.SysUserLabMapper;
import com.hjc.lss.mapper.SysUserMapper;
import com.hjc.lss.security.CaptchaService;
import com.hjc.lss.security.JwtService;
import com.hjc.lss.security.LoginAttemptGuard;
import com.hjc.lss.security.LoginUser;
import com.hjc.lss.service.AuditService;
import com.hjc.lss.service.AuthService;
import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

/**
 * 认证服务实现。
 *
 * <p>安全细节：
 * <ul>
 *   <li>验证码一次性，校验后立即失效；</li>
 *   <li>账号不存在与口令错误返回<b>相同</b>提示，避免账号枚举；</li>
 *   <li>失败次数按账号累计，连续 5 次锁定 10 分钟；</li>
 *   <li>登录成功与失败都写审计，便于排查异常登录。</li>
 * </ul></p>
 */
@Service
public class AuthServiceImpl implements AuthService {

    private static final Logger log = LoggerFactory.getLogger(AuthServiceImpl.class);

    private final SysUserMapper userMapper;
    private final SysRoleMapper roleMapper;
    private final SysUserLabMapper userLabMapper;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final CaptchaService captchaService;
    private final LoginAttemptGuard attemptGuard;
    private final AuditService auditService;

    public AuthServiceImpl(SysUserMapper userMapper, SysRoleMapper roleMapper, SysUserLabMapper userLabMapper,
                           PasswordEncoder passwordEncoder, JwtService jwtService, CaptchaService captchaService,
                           LoginAttemptGuard attemptGuard, AuditService auditService) {
        this.userMapper = userMapper;
        this.roleMapper = roleMapper;
        this.userLabMapper = userLabMapper;
        this.passwordEncoder = passwordEncoder;
        this.jwtService = jwtService;
        this.captchaService = captchaService;
        this.attemptGuard = attemptGuard;
        this.auditService = auditService;
    }

    @Override
    public CaptchaService.Captcha captcha() {
        return captchaService.generate();
    }

    @Override
    public TokenVO login(LoginCmd cmd) {
        if (!captchaService.verify(cmd.captchaId(), cmd.captchaCode())) {
            throw new BizException(ErrorCode.CAPTCHA_ERROR);
        }
        attemptGuard.ensureNotLocked(cmd.username());

        SysUser user = userMapper.selectOne(new LambdaQueryWrapper<SysUser>()
                .eq(SysUser::getUsername, cmd.username()));
        if (user == null || !passwordEncoder.matches(cmd.password(), user.getPassword())) {
            int remain = attemptGuard.onFailure(cmd.username());
            auditService.recordAsync(null, "LOGIN", cmd.username(), "FAIL", "口令错误，剩余 " + remain + " 次");
            throw new BizException(ErrorCode.LOGIN_FAILED, "账号或密码错误，还可尝试 " + remain + " 次");
        }
        if (user.getStatus() == null || user.getStatus() != 1) {
            throw new BizException(ErrorCode.ACCOUNT_DISABLED);
        }
        attemptGuard.onSuccess(cmd.username());

        LoginUser loginUser = buildLoginUser(user);
        userMapper.updateById(touchLastLogin(user));

        TokenVO token = issue(loginUser);
        auditService.recordAsync(loginUser, "LOGIN", cmd.username(), "SUCCESS", "登录成功");
        log.info("用户 {} 登录成功，角色 {}", cmd.username(), loginUser.roleCode());
        return token;
    }

    @Override
    public TokenVO refresh(String refreshToken) {
        Long userId = jwtService.parseRefreshToken(refreshToken);
        SysUser user = userMapper.selectById(userId);
        if (user == null || user.getStatus() == null || user.getStatus() != 1) {
            throw new BizException(ErrorCode.TOKEN_INVALID);
        }
        return issue(buildLoginUser(user));
    }

    /** 组装登录态：角色 + 权限码 + 数据权限（可见实验室） */
    public LoginUser buildLoginUser(SysUser user) {
        SysRole role = roleMapper.selectById(user.getRoleId());
        if (role == null) {
            throw new BizException(ErrorCode.ROLE_NOT_FOUND);
        }
        Set<String> perms = Arrays.stream(role.getPerms() == null ? new String[0] : role.getPerms().split(","))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .collect(Collectors.toCollection(LinkedHashSet::new));
        List<Long> labIds = userLabMapper.selectList(new LambdaQueryWrapper<SysUserLab>()
                        .eq(SysUserLab::getUserId, user.getId()))
                .stream().map(SysUserLab::getLabId).toList();
        return new LoginUser(user.getId(), user.getUsername(), user.getRealName(), role.getRoleCode(),
                role.getRoleName(), role.getRoleLevel(), perms, labIds);
    }

    private TokenVO issue(LoginUser loginUser) {
        String access = jwtService.createAccessToken(loginUser);
        String refresh = jwtService.createRefreshToken(loginUser);
        return new TokenVO(access, refresh, jwtService.expireAt(access), loginUser.realName(),
                loginUser.roleCode(), loginUser.roleName(), loginUser.roleLevel(), loginUser.labIds());
    }

    /** 只更新最近登录时间，避免整行覆盖把并发修改的其他字段冲掉 */
    private SysUser touchLastLogin(SysUser user) {
        SysUser update = new SysUser();
        update.setId(user.getId());
        update.setLastLogin(LocalDateTime.now());
        return update;
    }
}
