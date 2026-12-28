package com.hjc.lss.domain.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.time.LocalDate;

/**
 * 传感器设备台账实体，对应表 t_device（SRS 表 6-4）。
 *
 * <p>本类只做数据载体：不含业务判断，业务规则一律落在 service 层，
 * 以保证“数据—规则—流程”三层职责清晰、便于单元测试。</p>
 */
@TableName("t_device")
public class Device {

    /** 主键 */
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 设备编号，网关内唯一 */
    private String devCode;

    /** 所属网关，关联 t_gateway.id */
    private Long gwId;

    /** 所属实验室（冗余字段，用于数据权限过滤） */
    private Long labId;

    /** 设备类型：TH / SMOKE / GAS / DOOR */
    private String devType;

    /** 设备型号 */
    private String model;

    /** 安装位置描述 */
    private String installPos;

    /** 最近校准日期 */
    private LocalDate calibDate;

    /** 状态：1 启用 / 0 停用 */
    private Integer status;

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public String getDevCode() {
        return devCode;
    }

    public void setDevCode(String devCode) {
        this.devCode = devCode;
    }

    public Long getGwId() {
        return gwId;
    }

    public void setGwId(Long gwId) {
        this.gwId = gwId;
    }

    public Long getLabId() {
        return labId;
    }

    public void setLabId(Long labId) {
        this.labId = labId;
    }

    public String getDevType() {
        return devType;
    }

    public void setDevType(String devType) {
        this.devType = devType;
    }

    public String getModel() {
        return model;
    }

    public void setModel(String model) {
        this.model = model;
    }

    public String getInstallPos() {
        return installPos;
    }

    public void setInstallPos(String installPos) {
        this.installPos = installPos;
    }

    public LocalDate getCalibDate() {
        return calibDate;
    }

    public void setCalibDate(LocalDate calibDate) {
        this.calibDate = calibDate;
    }

    public Integer getStatus() {
        return status;
    }

    public void setStatus(Integer status) {
        this.status = status;
    }

    @Override
    public String toString() {
        return "Device{" + "id=" + id + '}';
    }
}
