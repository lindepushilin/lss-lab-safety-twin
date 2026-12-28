package com.hjc.lss.domain.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

/**
 * 用户与实验室的数据权限关系（n:m）实体，对应表 sys_user_lab（SRS SRS 2.2）。
 *
 * <p>本类只做数据载体：不含业务判断，业务规则一律落在 service 层，
 * 以保证“数据—规则—流程”三层职责清晰、便于单元测试。</p>
 */
@TableName("sys_user_lab")
public class SysUserLab {

    /** 主键 */
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 用户，关联 sys_user.id */
    private Long userId;

    /** 可见实验室，关联 t_lab.id */
    private Long labId;

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public Long getUserId() {
        return userId;
    }

    public void setUserId(Long userId) {
        this.userId = userId;
    }

    public Long getLabId() {
        return labId;
    }

    public void setLabId(Long labId) {
        this.labId = labId;
    }

    @Override
    public String toString() {
        return "SysUserLab{" + "id=" + id + '}';
    }
}
