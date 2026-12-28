package com.hjc.lss.domain.vo;

import java.util.List;

/**
 * 设备与测点三级树（SRS 5.1 表 5-1：网关/设备/测点三级树）。
 *
 * <p>一次查询把树装配好，避免前端“网关列表 1 次 + 每网关设备 1 次 + 每设备测点 1 次”的 N+1 请求。</p>
 */
public record DeviceTreeVO(Long labId, String labCode, String labName, List<GatewayNode> gateways) {

    /** 网关节点 */
    public record GatewayNode(Long id, String gwSn, Integer onlineStatus, String fwVersion,
                              List<DeviceNode> devices) {
    }

    /** 设备节点 */
    public record DeviceNode(Long id, String devCode, String devType, String installPos,
                             Integer status, List<MetricNode> metrics) {
    }

    /** 测点节点 */
    public record MetricNode(Long id, String metricCode, String name, String unit,
                             Integer status, java.math.BigDecimal coordX, java.math.BigDecimal coordY) {
    }
}
