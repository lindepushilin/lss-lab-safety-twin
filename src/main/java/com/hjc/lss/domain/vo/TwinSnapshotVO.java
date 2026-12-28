package com.hjc.lss.domain.vo;

import java.util.List;

/**
 * 孪生大屏快照（SRS 5.3 {@code pushSnapshot}）。
 *
 * <p>首屏一次性返回模型与全部点位（≤ 30 个测点，报文很小），
 * 之后由 WebSocket 只推送变化点位，实现“首屏快、增量省”。</p>
 *
 * @param labId       实验室 ID
 * @param labName     实验室名称
 * @param building    楼栋
 * @param floorNo     层号
 * @param floorId     楼层 ID
 * @param planUrl     平面图地址，前端作为 2.5D 模型底图
 * @param alarmCount  当前未关闭告警数，显示在顶部横幅
 * @param points      点位列表
 */
public record TwinSnapshotVO(Long labId, String labName, String building, Integer floorNo, Long floorId,
                             String planUrl, int alarmCount, List<TwinPointVO> points) {
}
