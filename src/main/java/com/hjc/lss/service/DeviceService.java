package com.hjc.lss.service;

import com.hjc.lss.common.api.PageResult;
import com.hjc.lss.domain.dto.DeviceSaveCmd;
import com.hjc.lss.domain.dto.GatewayRegisterCmd;
import com.hjc.lss.domain.dto.GatewaySaveCmd;
import com.hjc.lss.domain.dto.MetricSaveCmd;
import com.hjc.lss.domain.entity.Device;
import com.hjc.lss.domain.entity.Gateway;
import com.hjc.lss.domain.entity.Metric;
import com.hjc.lss.domain.vo.DeviceTreeVO;
import com.hjc.lss.domain.vo.GatewayRegisterVO;
import java.util.List;

/**
 * 设备与测点管理服务（功能模块 M01）。
 *
 * <p>方法名与 SRS 附录 A 需求追踪矩阵中的“代码模块”列一一对应，便于评审按行核对。</p>
 */
public interface DeviceService {

    /**
     * 网关接入注册（UC-M01-001，FR-M01-001）。
     *
     * @param cmd 序列号 + 时间戳 + 随机数 + HMAC 签名
     * @return 24 h 接入令牌与 Topic 前缀
     */
    GatewayRegisterVO registerGateway(GatewayRegisterCmd cmd);

    /** 新增/修改网关台账（管理员操作，密钥加密落库） */
    Gateway saveGateway(GatewaySaveCmd cmd);

    /** 新增/修改设备台账（FR-M01-002），新增时按设备类型自动创建默认测点 */
    Device saveDevice(DeviceSaveCmd cmd);

    /** 新增/修改测点（FR-M01-003） */
    Metric saveMetric(MetricSaveCmd cmd);

    /** 设备分页列表，支持按实验室与关键字筛选 */
    PageResult<Device> pageDevices(int pageNo, int pageSize, Long labId, String keyword);

    /** 指定实验室的网关列表（含在线状态） */
    List<Gateway> listGateways(Long labId);

    /** 指定设备下的测点列表 */
    List<Metric> listMetrics(Long deviceId);

    /** 网关/设备/测点三级树，供管理端左侧导航使用（SRS 5.1 表 5-1） */
    List<DeviceTreeVO> tree(Long labId);

    /** 按 ID 取测点，供孪生与看板复用 */
    Metric getMetric(Long metricId);
}
