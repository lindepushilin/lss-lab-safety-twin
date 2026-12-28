package com.hjc.lss.service;

import com.hjc.lss.domain.vo.TwinSnapshotVO;
import java.math.BigDecimal;

/**
 * 数字孪生服务（模块 M04）。
 *
 * <p>核心思想：把“测点 → 空间坐标”的绑定关系与实时值合成一份快照，
 * 前端只负责把快照画到 2.5D 楼层模型上，不需要理解业务阈值。</p>
 */
public interface TwinService {

    /** 绑定测点的平面坐标（FR-M01-003，SRS 5.3 {@code TwinService.bindPoint}） */
    void bindPoint(Long metricId, BigDecimal coordX, BigDecimal coordY);

    /** 组装当前快照（SRS 5.3 {@code pushSnapshot} 的数据来源） */
    TwinSnapshotVO snapshot(Long labId);

    /** 组装快照并通过 WebSocket 推送给订阅该实验室的大屏 */
    void pushSnapshot(Long labId);

    /** 首屏渲染：与 snapshot 同一数据源，单独命名以对应追踪矩阵中的 {@code render} */
    TwinSnapshotVO render(Long labId);

    /** 告警空间定位：把指定告警高亮到对应点位（FR-M04-003） */
    void highlight(Long labId, Long alarmId);
}
