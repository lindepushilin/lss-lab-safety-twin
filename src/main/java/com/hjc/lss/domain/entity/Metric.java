package com.hjc.lss.domain.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.math.BigDecimal;

/**
 * 测点定义、量程与空间坐标实体，对应表 t_metric（SRS 表 6-5）。
 *
 * <p>本类只做数据载体：不含业务判断，业务规则一律落在 service 层，
 * 以保证“数据—规则—流程”三层职责清晰、便于单元测试。</p>
 */
@TableName("t_metric")
public class Metric {

    /** 主键 */
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 测点编码，设备编号 + 物理量，如 TH-01-temp */
    private String metricCode;

    /** 所属设备，关联 t_device.id */
    private Long devId;

    /** 测点名称，如“温度” */
    private String name;

    /** 单位，如 ℃、%LEL */
    private String unit;

    /** 量程下限，用于越量程判定（FR-M02-002） */
    private BigDecimal rangeMin;

    /** 量程上限 */
    private BigDecimal rangeMax;

    /** 平面图 X 坐标（0—1 归一化） */
    private BigDecimal coordX;

    /** 平面图 Y 坐标（0—1 归一化） */
    private BigDecimal coordY;

    /** 状态：1 启用 / 0 停用 */
    private Integer status;

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public String getMetricCode() {
        return metricCode;
    }

    public void setMetricCode(String metricCode) {
        this.metricCode = metricCode;
    }

    public Long getDevId() {
        return devId;
    }

    public void setDevId(Long devId) {
        this.devId = devId;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getUnit() {
        return unit;
    }

    public void setUnit(String unit) {
        this.unit = unit;
    }

    public BigDecimal getRangeMin() {
        return rangeMin;
    }

    public void setRangeMin(BigDecimal rangeMin) {
        this.rangeMin = rangeMin;
    }

    public BigDecimal getRangeMax() {
        return rangeMax;
    }

    public void setRangeMax(BigDecimal rangeMax) {
        this.rangeMax = rangeMax;
    }

    public BigDecimal getCoordX() {
        return coordX;
    }

    public void setCoordX(BigDecimal coordX) {
        this.coordX = coordX;
    }

    public BigDecimal getCoordY() {
        return coordY;
    }

    public void setCoordY(BigDecimal coordY) {
        this.coordY = coordY;
    }

    public Integer getStatus() {
        return status;
    }

    public void setStatus(Integer status) {
        this.status = status;
    }

    @Override
    public String toString() {
        return "Metric{" + "id=" + id + '}';
    }
}
