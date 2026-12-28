package com.hjc.lss.domain.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.math.BigDecimal;

/**
 * 楼层（楼栋 + 层号），关联平面图资源实体，对应表 t_floor（SRS 表 6-1）。
 *
 * <p>本类只做数据载体：不含业务判断，业务规则一律落在 service 层，
 * 以保证“数据—规则—流程”三层职责清晰、便于单元测试。</p>
 */
@TableName("t_floor")
public class Floor {

    /** 主键 */
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 楼栋名称，如“化工楼” */
    private String building;

    /** 层号，地下为负值 */
    private Integer floorNo;

    /** 平面图资源地址，供孪生大屏渲染底图 */
    private String planUrl;

    /** 平面图与实际尺寸比例，默认 1.00 */
    private BigDecimal scaleRatio;

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public String getBuilding() {
        return building;
    }

    public void setBuilding(String building) {
        this.building = building;
    }

    public Integer getFloorNo() {
        return floorNo;
    }

    public void setFloorNo(Integer floorNo) {
        this.floorNo = floorNo;
    }

    public String getPlanUrl() {
        return planUrl;
    }

    public void setPlanUrl(String planUrl) {
        this.planUrl = planUrl;
    }

    public BigDecimal getScaleRatio() {
        return scaleRatio;
    }

    public void setScaleRatio(BigDecimal scaleRatio) {
        this.scaleRatio = scaleRatio;
    }

    @Override
    public String toString() {
        return "Floor{" + "id=" + id + '}';
    }
}
