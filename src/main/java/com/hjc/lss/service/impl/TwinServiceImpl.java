package com.hjc.lss.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.hjc.lss.common.api.ErrorCode;
import com.hjc.lss.common.exception.BizException;
import com.hjc.lss.domain.entity.Device;
import com.hjc.lss.domain.entity.Floor;
import com.hjc.lss.domain.entity.Lab;
import com.hjc.lss.domain.entity.Metric;
import com.hjc.lss.domain.enums.AlarmLevel;
import com.hjc.lss.domain.vo.TwinPointVO;
import com.hjc.lss.domain.vo.TwinSnapshotVO;
import com.hjc.lss.infrastructure.telemetry.LatestValueStore;
import com.hjc.lss.infrastructure.ws.TwinWebSocketHandler;
import com.hjc.lss.mapper.DeviceMapper;
import com.hjc.lss.mapper.FloorMapper;
import com.hjc.lss.mapper.LabMapper;
import com.hjc.lss.mapper.MetricMapper;
import com.hjc.lss.security.DataScopeGuard;
import com.hjc.lss.service.AlarmService;
import com.hjc.lss.service.AuditService;
import com.hjc.lss.service.TwinService;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;

/**
 * 数字孪生实现（SRS 5.3 {@code TwinServiceImpl}）。
 *
 * <p>快照组装的三次查询（测点、设备、告警）都在一次方法调用内完成，
 * 30 个测点的规模下响应时间在 10 ms 量级，满足“大屏首屏 ≤ 3 s”的指标。</p>
 *
 * <p>离线与过期处理（BR-010）：网关离线时点位取“最后已知值”，
 * 前端置灰并显示数据时间，绝不让大屏出现空白或 0 值误导值班人员。</p>
 */
@Service
public class TwinServiceImpl implements TwinService {

    /** 超过该秒数未更新视为“数据暂停” */
    private static final long STALE_SECONDS = 90;

    /**
     * 按设备类型给出安装标高（米，室内地坪起算）。
     *
     * <p>为什么由后端算而不是前端猜：同一间实验室里传感器本来就分层安装，
     * 高度是设备的物理属性，属于台账数据。前端只负责把 z 画出来，
     * 换个前端也不会把烟感画到地面上。</p>
     *
     * <p>取值依据：烟感贴顶（GB 50116 要求探测器至顶棚距离 0.1—0.3 m，层高 3.2 m 取 2.90）；
     * 可燃气体测的是有机溶剂蒸气（比空气重），GB/T 50493-2019 规定探测器距地坪 0.3—0.6 m，取 0.42；
     * 温湿度壁挂高处 2.30（避开热源与人员呼吸带）；门磁装在门框边 1.15。
     * 这些是<b>演示台账的工程近似值</b>，真实工程以设计图纸为准。</p>
     */
    static double installZ(String devType, String installPos) {
        String type = devType == null ? "" : devType.trim().toUpperCase();
        String pos = installPos == null ? "" : installPos;
        if (pos.contains("顶棚")) {
            return 2.90;
        }
        return switch (type) {
            case "SMOKE" -> 2.90;
            case "GAS" -> 0.42;
            // 有毒气体按 GB/T 50493-2019 分轻重：本项目的氯气（比空气重）、VOC 蒸气
            // （苯/丙酮等多数有机溶剂蒸气比空气重）都取下限区间 0.30—0.60 m，取 0.42
            case "TOXIC" -> 0.42;
            // 漏液绳铺在槽体下方地面，取 0.08 m（盘体半厚 0.05 m，不穿地坪）
            case "LEAK" -> 0.08;
            // 粉尘取呼吸带高度 1.50 m（GBZ 2.1 要求按作业人员呼吸带采样）
            case "DUST" -> 1.50;
            // 排风风速探头插在排风罩支管内，取 2.60 m（吊顶下 0.6 m 的支管标高）
            case "WIND" -> 2.60;
            // 炉膛热电偶从炉顶插入炉膛，炉体高 0.95 m，铠装杆露出炉顶接线盒，取 1.10 m
            case "OVEN" -> 1.10;
            case "TH" -> 2.30;
            case "DOOR" -> 1.15;
            default -> 1.30;
        };
    }

    private final MetricMapper metricMapper;
    private final DeviceMapper deviceMapper;
    private final LabMapper labMapper;
    private final FloorMapper floorMapper;
    private final LatestValueStore latestValueStore;
    private final TwinWebSocketHandler twinChannel;
    private final AlarmService alarmService;
    private final DataScopeGuard dataScopeGuard;
    private final AuditService auditService;

    public TwinServiceImpl(MetricMapper metricMapper, DeviceMapper deviceMapper, LabMapper labMapper,
                           FloorMapper floorMapper, LatestValueStore latestValueStore,
                           TwinWebSocketHandler twinChannel, AlarmService alarmService,
                           DataScopeGuard dataScopeGuard, AuditService auditService) {
        this.metricMapper = metricMapper;
        this.deviceMapper = deviceMapper;
        this.labMapper = labMapper;
        this.floorMapper = floorMapper;
        this.latestValueStore = latestValueStore;
        this.twinChannel = twinChannel;
        this.alarmService = alarmService;
        this.dataScopeGuard = dataScopeGuard;
        this.auditService = auditService;
    }

    @Override
    public void bindPoint(Long metricId, BigDecimal coordX, BigDecimal coordY) {
        Metric metric = metricMapper.selectById(metricId);
        if (metric == null) {
            throw new BizException(ErrorCode.METRIC_NOT_FOUND);
        }
        Device device = deviceMapper.selectById(metric.getDevId());
        dataScopeGuard.assertLab(device == null ? null : device.getLabId());

        // 坐标越界直接拒绝：归一化坐标只允许 0—1（SRS 6.2 表 6-5）
        if (coordX.doubleValue() < 0 || coordX.doubleValue() > 1
                || coordY.doubleValue() < 0 || coordY.doubleValue() > 1) {
            throw new BizException(ErrorCode.COORD_OUT_OF_RANGE);
        }
        Metric update = new Metric();
        update.setId(metricId);
        update.setCoordX(coordX);
        update.setCoordY(coordY);
        metricMapper.updateById(update);
    }

    @Override
    public TwinSnapshotVO snapshot(Long labId) {
        dataScopeGuard.assertLab(labId);
        Lab lab = labMapper.selectById(labId);
        if (lab == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "实验室不存在");
        }
        Floor floor = floorMapper.selectById(lab.getFloorId());

        List<Device> devices = deviceMapper.selectList(new LambdaQueryWrapper<Device>()
                .eq(Device::getLabId, labId).eq(Device::getStatus, 1));
        if (devices.isEmpty()) {
            return new TwinSnapshotVO(labId, lab.getLabName(),
                    floor == null ? "-" : floor.getBuilding(), floor == null ? null : floor.getFloorNo(),
                    lab.getFloorId(), floor == null ? null : floor.getPlanUrl(), 0, List.of());
        }
        Map<Long, Device> deviceMap = devices.stream()
                .collect(Collectors.toMap(Device::getId, Function.identity()));
        List<Metric> metrics = metricMapper.selectList(new LambdaQueryWrapper<Metric>()
                .in(Metric::getDevId, deviceMap.keySet()).eq(Metric::getStatus, 1));
        Map<Long, Integer> alarmLevels = alarmService.openLevelByMetric(labId);

        List<TwinPointVO> points = new ArrayList<>();
        for (Metric metric : metrics) {
            if (metric.getCoordX() == null || metric.getCoordY() == null) {
                // 未绑定坐标的测点不出现在大屏上，由管理员在平面图上拖拽定位
                continue;
            }
            Device device = deviceMap.get(metric.getDevId());
            LatestValueStore.Latest latest = latestValueStore.get(metric.getId());
            int level = alarmLevels.getOrDefault(metric.getId(), 0);
            boolean stale = latest == null || latest.ts() == null
                    || Duration.between(latest.ts(), LocalDateTime.now()).getSeconds() > STALE_SECONDS;
            // level=0 时用中性灰蓝色，避免与三级告警色混淆（BR-011）
            String color = level == 0 ? "#8FA3BF" : AlarmLevel.of(level).getColor();
            String devType = device == null ? "OTHER" : device.getDevType();
            double z = installZ(devType, device == null ? null : device.getInstallPos());
            points.add(new TwinPointVO(metric.getId(), metric.getName(),
                    device == null ? "-" : device.getDevCode(), devType, metric.getUnit(),
                    latest == null ? null : latest.value(),
                    latest == null ? 1 : latest.quality(),
                    metric.getCoordX().doubleValue(), metric.getCoordY().doubleValue(), z,
                    level, color, latest == null ? null : latest.ts(), stale));
        }
        int alarmCount = (int) alarmService.countOpen(labId);
        return new TwinSnapshotVO(labId, lab.getLabName(),
                floor == null ? "-" : floor.getBuilding(), floor == null ? null : floor.getFloorNo(),
                lab.getFloorId(), floor == null ? null : floor.getPlanUrl(), alarmCount, points);
    }

    @Override
    public TwinSnapshotVO render(Long labId) {
        return snapshot(labId);
    }

    @Override
    public void pushSnapshot(Long labId) {
        try {
            twinChannel.push(labId, snapshot(labId));
        } catch (RuntimeException e) {
            // 推送失败不影响遥测入库：大屏下次轮询或重连后会拿到最新快照
            auditService.recordAsync(null, "TWIN_PUSH", "lab:" + labId, "FAIL", e.getMessage());
        }
    }

    @Override
    public void highlight(Long labId, Long alarmId) {
        twinChannel.push(labId, Map.of("labId", labId, "alarmId", alarmId, "action", "highlight"));
    }
}
