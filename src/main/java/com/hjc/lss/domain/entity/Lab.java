package com.hjc.lss.domain.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 实验室基础信息与风险等级实体，对应表 t_lab（SRS 表 6-2）。
 *
 * <p>本类只做数据载体：不含业务判断，业务规则一律落在 service 层，
 * 以保证“数据—规则—流程”三层职责清晰、便于单元测试。</p>
 */
@TableName("t_lab")
public class Lab {

    /** 主键 */
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 实验室编号，如 LAB-A301 */
    private String labCode;

    /** 实验室名称 */
    private String labName;

    /** 所属楼层，关联 t_floor.id */
    private Long floorId;

    /** 实验室负责人，关联 sys_user.id（告警通知对象来源） */
    private Long managerId;

    /** 风险等级：1 低 / 2 中 / 3 高 */
    private Integer riskLevel;

    /** 面积（㎡） */
    private BigDecimal area;

    /** 状态：1 启用 / 0 停用 */
    private Integer status;

    /** 创建时间 */
    private LocalDateTime createdAt;

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public String getLabCode() {
        return labCode;
    }

    public void setLabCode(String labCode) {
        this.labCode = labCode;
    }

    public String getLabName() {
        return labName;
    }

    public void setLabName(String labName) {
        this.labName = labName;
    }

    public Long getFloorId() {
        return floorId;
    }

    public void setFloorId(Long floorId) {
        this.floorId = floorId;
    }

    public Long getManagerId() {
        return managerId;
    }

    public void setManagerId(Long managerId) {
        this.managerId = managerId;
    }

    public Integer getRiskLevel() {
        return riskLevel;
    }

    public void setRiskLevel(Integer riskLevel) {
        this.riskLevel = riskLevel;
    }

    public BigDecimal getArea() {
        return area;
    }

    public void setArea(BigDecimal area) {
        this.area = area;
    }

    public Integer getStatus() {
        return status;
    }

    public void setStatus(Integer status) {
        this.status = status;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(LocalDateTime createdAt) {
        this.createdAt = createdAt;
    }

    @Override
    public String toString() {
        return "Lab{" + "id=" + id + '}';
    }
}
