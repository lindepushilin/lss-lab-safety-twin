package com.hjc.lss.domain.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.time.LocalDateTime;

/**
 * 边缘网关台账与在线状态实体，对应表 t_gateway（SRS 表 6-3）。
 *
 * <p>本类只做数据载体：不含业务判断，业务规则一律落在 service 层，
 * 以保证“数据—规则—流程”三层职责清晰、便于单元测试。</p>
 */
@TableName("t_gateway")
public class Gateway {

    /** 主键 */
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 网关序列号，全局唯一（BR-001） */
    private String gwSn;

    /** 所属实验室，关联 t_lab.id */
    private Long labId;

    /** 预置密钥密文（AES-256），任何接口都不得回传 */
    private String secretCipher;

    /** 固件版本号 */
    private String fwVersion;

    /** 在线状态：1 在线 / 0 离线（BR-010） */
    private Integer onlineStatus;

    /** 最后一次心跳时间 */
    private LocalDateTime lastHeartbeat;

    /** 接入令牌到期时间 */
    private LocalDateTime tokenExpire;

    /** 台账状态：1 启用 / 0 停用 */
    private Integer status;

    /** 创建时间 */
    private LocalDateTime createdAt;

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public String getGwSn() {
        return gwSn;
    }

    public void setGwSn(String gwSn) {
        this.gwSn = gwSn;
    }

    public Long getLabId() {
        return labId;
    }

    public void setLabId(Long labId) {
        this.labId = labId;
    }

    public String getSecretCipher() {
        return secretCipher;
    }

    public void setSecretCipher(String secretCipher) {
        this.secretCipher = secretCipher;
    }

    public String getFwVersion() {
        return fwVersion;
    }

    public void setFwVersion(String fwVersion) {
        this.fwVersion = fwVersion;
    }

    public Integer getOnlineStatus() {
        return onlineStatus;
    }

    public void setOnlineStatus(Integer onlineStatus) {
        this.onlineStatus = onlineStatus;
    }

    public LocalDateTime getLastHeartbeat() {
        return lastHeartbeat;
    }

    public void setLastHeartbeat(LocalDateTime lastHeartbeat) {
        this.lastHeartbeat = lastHeartbeat;
    }

    public LocalDateTime getTokenExpire() {
        return tokenExpire;
    }

    public void setTokenExpire(LocalDateTime tokenExpire) {
        this.tokenExpire = tokenExpire;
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
        return "Gateway{" + "id=" + id + '}';
    }
}
