package com.hjc.lss.domain.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.time.LocalDateTime;

/**
 * 告警处置结果，与告警一对一实体，对应表 t_alarm_handle（SRS 表 6-8）。
 *
 * <p>本类只做数据载体：不含业务判断，业务规则一律落在 service 层，
 * 以保证“数据—规则—流程”三层职责清晰、便于单元测试。</p>
 */
@TableName("t_alarm_handle")
public class AlarmHandle {

    /** 主键 */
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 关联告警，唯一约束保证一对一 */
    private Long alarmId;

    /** 处置结果：1 误报 / 2 已处理 / 3 需维修 */
    private Integer handleResult;

    /** 处置说明，不少于 10 字（BR-008） */
    private String handleDesc;

    /** 现场照片地址 */
    private String photoUrl;

    /** 处置人，关联 sys_user.id */
    private Long handleBy;

    /** 处置完成时间 */
    private LocalDateTime handleTime;

    /** 处置时长（秒），由系统计算 */
    private Integer durationSec;

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public Long getAlarmId() {
        return alarmId;
    }

    public void setAlarmId(Long alarmId) {
        this.alarmId = alarmId;
    }

    public Integer getHandleResult() {
        return handleResult;
    }

    public void setHandleResult(Integer handleResult) {
        this.handleResult = handleResult;
    }

    public String getHandleDesc() {
        return handleDesc;
    }

    public void setHandleDesc(String handleDesc) {
        this.handleDesc = handleDesc;
    }

    public String getPhotoUrl() {
        return photoUrl;
    }

    public void setPhotoUrl(String photoUrl) {
        this.photoUrl = photoUrl;
    }

    public Long getHandleBy() {
        return handleBy;
    }

    public void setHandleBy(Long handleBy) {
        this.handleBy = handleBy;
    }

    public LocalDateTime getHandleTime() {
        return handleTime;
    }

    public void setHandleTime(LocalDateTime handleTime) {
        this.handleTime = handleTime;
    }

    public Integer getDurationSec() {
        return durationSec;
    }

    public void setDurationSec(Integer durationSec) {
        this.durationSec = durationSec;
    }

    @Override
    public String toString() {
        return "AlarmHandle{" + "id=" + id + '}';
    }
}
