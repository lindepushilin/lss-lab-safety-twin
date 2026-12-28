package com.hjc.lss.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.hjc.lss.common.api.ErrorCode;
import com.hjc.lss.common.api.PageResult;
import com.hjc.lss.common.exception.BizException;
import com.hjc.lss.common.util.AesCipher;
import com.hjc.lss.common.util.MaskUtils;
import com.hjc.lss.domain.entity.SysRole;
import com.hjc.lss.domain.entity.SysUser;
import com.hjc.lss.domain.entity.SysUserLab;
import com.hjc.lss.domain.vo.UserVO;
import com.hjc.lss.mapper.SysRoleMapper;
import com.hjc.lss.mapper.SysUserLabMapper;
import com.hjc.lss.mapper.SysUserMapper;
import com.hjc.lss.security.UserContext;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 用户与权限管理（FR-M05-003）。
 *
 * <p>这里集中处理三件容易做错的事：
 * <ol>
 *   <li>口令只以 bcrypt(cost=10) 落库，接口永远不回显口令；重置口令同样只写密文。</li>
 *   <li>手机号以 AES-256 密文落库，列表返回前脱敏为 138****8888。</li>
 *   <li>“能看哪几间实验室”写在 sys_user_lab，授权时整体替换而不是逐条增删，
 *       避免残留旧权限（越权往往就出在“删了但没删干净”）。</li>
 * </ol>
 */
@Service
public class UserService {

    private final SysUserMapper userMapper;
    private final SysRoleMapper roleMapper;
    private final SysUserLabMapper userLabMapper;
    private final PasswordEncoder passwordEncoder;
    private final AesCipher aesCipher;
    private final AuditService auditService;

    public UserService(SysUserMapper userMapper, SysRoleMapper roleMapper, SysUserLabMapper userLabMapper,
                       PasswordEncoder passwordEncoder, AesCipher aesCipher, AuditService auditService) {
        this.userMapper = userMapper;
        this.roleMapper = roleMapper;
        this.userLabMapper = userLabMapper;
        this.passwordEncoder = passwordEncoder;
        this.aesCipher = aesCipher;
        this.auditService = auditService;
    }

    /** 用户分页：支持按账号/姓名模糊搜索与状态过滤 */
    public PageResult<UserVO> page(int pageNo, int pageSize, String keyword, Integer status) {
        Page<SysUser> page = userMapper.selectPage(new Page<>(pageNo, pageSize),
                new LambdaQueryWrapper<SysUser>()
                        .eq(status != null, SysUser::getStatus, status)
                        .and(keyword != null && !keyword.isBlank(),
                                w -> w.like(SysUser::getUsername, keyword).or().like(SysUser::getRealName, keyword))
                        .orderByAsc(SysUser::getId));
        List<SysUser> records = page.getRecords();
        if (records.isEmpty()) {
            return new PageResult<>(page.getTotal(), pageNo, pageSize, List.of());
        }

        Map<Long, SysRole> roles = roleMapper.selectList(null).stream()
                .collect(Collectors.toMap(SysRole::getId, r -> r));
        Map<Long, List<Long>> labMap = userLabMapper.selectList(new LambdaQueryWrapper<SysUserLab>()
                        .in(SysUserLab::getUserId, records.stream().map(SysUser::getId).toList()))
                .stream().collect(Collectors.groupingBy(SysUserLab::getUserId,
                        Collectors.mapping(SysUserLab::getLabId, Collectors.toList())));

        List<UserVO> rows = records.stream().map(user -> {
            SysRole role = roles.get(user.getRoleId());
            return new UserVO(user.getId(), user.getUsername(), user.getRealName(),
                    MaskUtils.phone(aesCipher.decrypt(user.getPhone())),
                    user.getRoleId(),
                    role == null ? "-" : role.getRoleCode(),
                    role == null ? "-" : role.getRoleName(),
                    user.getStatus(), labMap.getOrDefault(user.getId(), List.of()),
                    user.getLastLogin());
        }).toList();
        return new PageResult<>(page.getTotal(), pageNo, pageSize, rows);
    }

    /** 角色下拉列表 */
    public List<SysRole> listRoles() {
        return roleMapper.selectList(new LambdaQueryWrapper<SysRole>().orderByAsc(SysRole::getRoleLevel));
    }

    /**
     * 新增或修改用户。
     *
     * @param user     用户信息；新增时必须带明文 {@code plainPassword}
     * @param labIds   可见实验室列表，为空表示不授权（非管理员将看不到任何数据）
     */
    @Transactional(rollbackFor = Exception.class)
    public Long save(SysUser user, String plainPassword, List<Long> labIds) {
        if (user.getId() == null) {
            Long dup = userMapper.selectCount(new LambdaQueryWrapper<SysUser>()
                    .eq(SysUser::getUsername, user.getUsername()));
            if (dup != null && dup > 0) {
                throw new BizException(ErrorCode.BAD_REQUEST, "登录账号已存在");
            }
            if (plainPassword == null || plainPassword.length() < 6) {
                throw new BizException(ErrorCode.BAD_REQUEST, "初始口令不得少于 6 位");
            }
            user.setPassword(passwordEncoder.encode(plainPassword));
            user.setStatus(user.getStatus() == null ? 1 : user.getStatus());
            if (user.getPhone() != null && !user.getPhone().isEmpty()) {
                user.setPhone(aesCipher.encrypt(user.getPhone()));
            }
            userMapper.insert(user);
        } else {
            SysUser exist = userMapper.selectById(user.getId());
            if (exist == null) {
                throw new BizException(ErrorCode.NOT_FOUND, "用户不存在");
            }
            // 口令与手机号单独处理：不在这条更新路径里覆盖
            user.setPassword(null);
            if (user.getPhone() != null && !user.getPhone().isEmpty()) {
                user.setPhone(aesCipher.encrypt(user.getPhone()));
            }
            userMapper.updateById(user);
        }
        grant(user.getId(), labIds);
        auditService.record(UserContext.require(), "CONFIG_CHANGE", "user:" + user.getId(),
                "SUCCESS", "保存用户 " + user.getUsername());
        return user.getId();
    }

    /** 整体替换用户的实验室数据权限 */
    @Transactional(rollbackFor = Exception.class)
    public void grant(Long userId, List<Long> labIds) {
        userLabMapper.delete(new LambdaQueryWrapper<SysUserLab>().eq(SysUserLab::getUserId, userId));
        if (labIds == null || labIds.isEmpty()) {
            return;
        }
        for (Long labId : labIds.stream().distinct().toList()) {
            SysUserLab relation = new SysUserLab();
            relation.setUserId(userId);
            relation.setLabId(labId);
            userLabMapper.insert(relation);
        }
    }

    /** 重置口令：写 bcrypt 密文，不返回明文 */
    public void resetPassword(Long userId, String plainPassword) {
        if (plainPassword == null || plainPassword.length() < 6) {
            throw new BizException(ErrorCode.BAD_REQUEST, "新口令不得少于 6 位");
        }
        SysUser update = new SysUser();
        update.setId(userId);
        update.setPassword(passwordEncoder.encode(plainPassword));
        userMapper.updateById(update);
        auditService.record(UserContext.require(), "CONFIG_CHANGE", "user:" + userId,
                "SUCCESS", "重置登录口令");
    }

    /** 启用/禁用账号；管理员禁用后立即无法登录（BR-008：5 次失败锁 10 分钟之外的强手段） */
    public void setStatus(Long userId, int status) {
        SysUser update = new SysUser();
        update.setId(userId);
        update.setStatus(status);
        userMapper.updateById(update);
        auditService.record(UserContext.require(), "CONFIG_CHANGE", "user:" + userId,
                "SUCCESS", status == 1 ? "启用账号" : "禁用账号");
    }
}
