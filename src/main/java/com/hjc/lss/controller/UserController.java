package com.hjc.lss.controller;

import com.hjc.lss.common.api.PageResult;
import com.hjc.lss.common.api.Result;
import com.hjc.lss.domain.entity.SysRole;
import com.hjc.lss.domain.entity.SysUser;
import com.hjc.lss.domain.vo.UserVO;
import com.hjc.lss.security.RequirePermission;
import com.hjc.lss.service.UserService;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 用户与权限管理接口（FR-M05-003）。
 *
 * <p>权限控制分两层：接口级用 {@code @RequirePermission("user:write")}，
 * 数据级在 service 内按 {@code sys_user_lab} 过滤。管理员是例外（roleLevel=1，可见全部实验室），
 * 因此这里不硬编码“只有管理员能改用户”，而是靠权限码表达——将来新增“实验室负责人可维护本室账号”
 * 只需要改角色权限码，不用改代码。</p>
 */
@RestController
@RequestMapping("/api/user")
public class UserController {

    private final UserService userService;

    public UserController(UserService userService) {
        this.userService = userService;
    }

    /** 用户分页：手机号已脱敏，口令永不返回 */
    @GetMapping("/page")
    @RequirePermission("user:read")
    public Result<PageResult<UserVO>> page(@RequestParam(defaultValue = "1") int pageNo,
                                          @RequestParam(defaultValue = "20") int pageSize,
                                          @RequestParam(required = false) String keyword,
                                          @RequestParam(required = false) Integer status) {
        return Result.ok(userService.page(pageNo, pageSize, keyword, status));
    }

    /** 角色下拉列表 */
    @GetMapping("/roles")
    @RequirePermission("user:read")
    public Result<List<SysRole>> roles() {
        return Result.ok(userService.listRoles());
    }

    /** 新增/修改用户；新增时必须给初始口令，修改时可留空 */
    @PostMapping
    @RequirePermission("user:write")
    public Result<Long> save(@RequestBody SaveUserCmd cmd) {
        SysUser user = new SysUser();
        user.setId(cmd.id());
        user.setUsername(cmd.username());
        user.setRealName(cmd.realName());
        user.setPhone(cmd.phone());
        user.setRoleId(cmd.roleId());
        user.setStatus(cmd.status());
        return Result.ok(userService.save(user, cmd.plainPassword(), cmd.labIds()));
    }

    /** 授权实验室：整体替换，避免残留旧权限 */
    @PostMapping("/{userId}/grant")
    @RequirePermission("user:write")
    public Result<Void> grant(@PathVariable Long userId, @RequestBody List<Long> labIds) {
        userService.grant(userId, labIds);
        return Result.ok();
    }

    /** 重置口令（只写密文，不回显） */
    @PostMapping("/{userId}/reset-password")
    @RequirePermission("user:write")
    public Result<Void> resetPassword(@PathVariable Long userId, @RequestParam String plainPassword) {
        userService.resetPassword(userId, plainPassword);
        return Result.ok();
    }

    /** 启用/禁用账号 */
    @PostMapping("/{userId}/status")
    @RequirePermission("user:write")
    public Result<Void> status(@PathVariable Long userId, @RequestParam int status) {
        userService.setStatus(userId, status);
        return Result.ok();
    }

    /**
     * 保存用户的入参。
     *
     * <p>单独定义而不是直接收 {@link SysUser}：实体里含 password 字段，
     * 直接绑实体容易被构造出“带明文口令的实体”，接口边界上就把它挡住。</p>
     */
    public record SaveUserCmd(Long id,
                              @NotBlank(message = "请填写登录账号") String username,
                              @NotBlank(message = "请填写真实姓名") String realName,
                              String phone,
                              @NotNull(message = "请选择角色") Long roleId,
                              Integer status,
                              String plainPassword,
                              List<Long> labIds) {
    }
}
