package com.hjc.lss.domain.vo;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 孪生大屏上的一个点位（FR-M04-002、FR-M04-003）。
 *
 * <p>为了让前端能把不同传感器画成不同形状（而不是一律立柱加小球），
 * 这里除了坐标还给出<b>设备类型</b>与<b>安装标高</b>：同一间实验室里
 * 温湿度、烟感、气体、门磁本来就装在不同高度，前端按 z 分层摆放，
 * 几何体与标签才不会互相压盖。</p>
 *
 * @param metricId 测点 ID
 * @param name     测点名称
 * @param devCode  设备编号
 * @param devType  设备类型：TH 温湿度 / SMOKE 烟感 / GAS 可燃气体 / DOOR 门磁 / OTHER 其它
 * @param unit     单位
 * @param value    最新值（离线时为最后已知值）
 * @param quality  质量位
 * @param x        归一化 X 坐标
 * @param y        归一化 Y 坐标
 * @param z        安装标高（米，室内地坪起算），前端据此做垂直分层
 * @param level    告警等级，0 正常；>0 时前端闪烁（一级红色 #C00000）
 * @param color    颜色值，直接取 AlarmLevel 中的固定色，避免前后端各写一份
 * @param ts       数据时间
 * @param stale    是否为离线/过期数据（true 时置灰）
 */
public record TwinPointVO(Long metricId, String name, String devCode, String devType, String unit,
                          BigDecimal value, Integer quality, double x, double y, double z,
                          int level, String color, LocalDateTime ts, boolean stale) {
}
