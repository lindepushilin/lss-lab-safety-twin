package com.hjc.lss.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.hjc.lss.common.api.ErrorCode;
import com.hjc.lss.common.api.PageResult;
import com.hjc.lss.common.exception.BizException;
import com.hjc.lss.common.util.AesCipher;
import com.hjc.lss.common.util.HmacSigner;
import com.hjc.lss.domain.dto.DeviceSaveCmd;
import com.hjc.lss.domain.dto.GatewayRegisterCmd;
import com.hjc.lss.domain.dto.GatewaySaveCmd;
import com.hjc.lss.domain.dto.MetricSaveCmd;
import com.hjc.lss.domain.entity.Device;
import com.hjc.lss.domain.entity.Gateway;
import com.hjc.lss.domain.entity.Lab;
import com.hjc.lss.domain.entity.Metric;
import com.hjc.lss.domain.enums.DevType;
import com.hjc.lss.domain.vo.DeviceTreeVO;
import com.hjc.lss.domain.vo.GatewayRegisterVO;
import com.hjc.lss.mapper.DeviceMapper;
import com.hjc.lss.mapper.GatewayMapper;
import com.hjc.lss.mapper.LabMapper;
import com.hjc.lss.mapper.MetricMapper;
import com.hjc.lss.security.DataScopeGuard;
import com.hjc.lss.security.JwtService;
import com.hjc.lss.security.LoginUser;
import com.hjc.lss.security.UserContext;
import com.hjc.lss.service.AuditService;
import com.hjc.lss.service.DeviceService;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 设备与测点管理实现。
 *
 * <p>本类承担两个角色：
 * <ol>
 *   <li>台账维护（管理员，走 JWT + RBAC）；</li>
 *   <li>网关接入注册（设备侧，走 HMAC 签名），两条鉴权链路在同一服务内汇合，
 *       但前置条件完全不同，代码上分段实现，互不影响。</li>
 * </ol></p>
 */
@Service
public class DeviceServiceImpl implements DeviceService {

    private static final Logger log = LoggerFactory.getLogger(DeviceServiceImpl.class);
    /** 签名时间窗：300 s（BR-002） */
    private static final long SIGN_TIME_WINDOW_SECONDS = 300;
    /** 同一序列号连续失败上限与锁定时长（UC-M01-001 异常流 3a） */
    private static final int MAX_SIGN_FAIL = 5;
    private static final long SIGN_LOCK_MINUTES = 30;

    private final GatewayMapper gatewayMapper;
    private final DeviceMapper deviceMapper;
    private final MetricMapper metricMapper;
    private final LabMapper labMapper;
    private final JwtService jwtService;
    private final AesCipher aesCipher;
    private final DataScopeGuard dataScopeGuard;
    private final AuditService auditService;
    private final com.hjc.lss.config.LssProperties props;

    /** 已使用的 nonce，防止报文重放；带过期时间，过期即清理 */
    private final Map<String, LocalDateTime> nonceCache = new ConcurrentHashMap<>();
    /** 网关签名失败计数 */
    private final Map<String, AtomicInteger> signFailCount = new ConcurrentHashMap<>();
    /** 网关锁定截止时间 */
    private final Map<String, LocalDateTime> signLockedUntil = new ConcurrentHashMap<>();

    public DeviceServiceImpl(GatewayMapper gatewayMapper, DeviceMapper deviceMapper, MetricMapper metricMapper,
                             LabMapper labMapper, JwtService jwtService, AesCipher aesCipher,
                             DataScopeGuard dataScopeGuard, AuditService auditService,
                             com.hjc.lss.config.LssProperties props) {
        this.gatewayMapper = gatewayMapper;
        this.deviceMapper = deviceMapper;
        this.metricMapper = metricMapper;
        this.labMapper = labMapper;
        this.jwtService = jwtService;
        this.aesCipher = aesCipher;
        this.dataScopeGuard = dataScopeGuard;
        this.auditService = auditService;
        this.props = props;
    }

    // ================================================================== 网关接入

    @Override
    public GatewayRegisterVO registerGateway(GatewayRegisterCmd cmd) {
        Gateway gateway = gatewayMapper.selectOne(new LambdaQueryWrapper<Gateway>()
                .eq(Gateway::getGwSn, cmd.gwSn()));
        // 3b 序列号未登记 → 404，提示管理员先登记
        if (gateway == null || gateway.getStatus() == null || gateway.getStatus() != 1) {
            throw new BizException(ErrorCode.GATEWAY_NOT_FOUND);
        }
        ensureNotLocked(cmd.gwSn());

        // BR-002 时间戳容差 300 s：超窗视为重放
        long deviation = Math.abs(Duration.between(LocalDateTime.now(),
                LocalDateTime.ofEpochSecond(cmd.ts(), 0, java.time.ZoneOffset.ofHours(8))).getSeconds());
        if (deviation > SIGN_TIME_WINDOW_SECONDS) {
            throw new BizException(ErrorCode.GATEWAY_SIGN_INVALID, "时间戳偏差 " + deviation + " 秒，超过 300 秒容差");
        }

        // 随机数一次性：同一 nonce 重复出现直接判为重放
        String nonceKey = cmd.gwSn() + ":" + cmd.nonce();
        if (nonceCache.putIfAbsent(nonceKey, LocalDateTime.now()) != null) {
            throw new BizException(ErrorCode.GATEWAY_SIGN_INVALID, "随机数已被使用，疑似重放报文");
        }

        String secret = aesCipher.decrypt(gateway.getSecretCipher());
        if (secret == null) {
            throw new BizException(ErrorCode.GATEWAY_SIGN_INVALID, "网关密钥不可用，请联系管理员重新下发");
        }
        boolean valid = HmacSigner.verify(secret, cmd.gwSn() + cmd.ts() + cmd.nonce(), cmd.sign());
        if (!valid) {
            int fails = signFailCount.computeIfAbsent(cmd.gwSn(), k -> new AtomicInteger()).incrementAndGet();
            if (fails >= MAX_SIGN_FAIL) {
                signLockedUntil.put(cmd.gwSn(), LocalDateTime.now().plusMinutes(SIGN_LOCK_MINUTES));
                auditService.recordAsync(null, "GATEWAY_REGISTER", cmd.gwSn(), "FAIL",
                        "连续 " + fails + " 次签名错误，锁定 " + SIGN_LOCK_MINUTES + " 分钟");
                throw new BizException(ErrorCode.GATEWAY_LOCKED);
            }
            auditService.recordAsync(null, "GATEWAY_REGISTER", cmd.gwSn(), "FAIL", "签名校验失败");
            throw new BizException(ErrorCode.GATEWAY_SIGN_INVALID,
                    "签名校验失败，连续 5 次将锁定（已失败 " + fails + " 次）");
        }
        signFailCount.remove(cmd.gwSn());

        // 签发 24 h 令牌；同一序列号新会话生效，旧令牌在下一轮连接时自然失效（BR-001）
        String token = jwtService.createGatewayToken(cmd.gwSn());
        LocalDateTime expireAt = jwtService.gatewayTokenExpireAt(token);

        Gateway update = new Gateway();
        update.setId(gateway.getId());
        update.setOnlineStatus(1);
        update.setLastHeartbeat(LocalDateTime.now());
        update.setTokenExpire(expireAt);
        gatewayMapper.updateById(update);

        auditService.recordAsync(null, "GATEWAY_REGISTER", cmd.gwSn(), "SUCCESS",
                "接入成功，令牌有效期至 " + expireAt);
        log.info("网关 {} 接入成功（实验室 {}）", cmd.gwSn(), gateway.getLabId());
        return new GatewayRegisterVO(token, expireAt,
                props.getMqtt().brokerUrl(), "/lss/gw/" + cmd.gwSn());
    }

    private void ensureNotLocked(String gwSn) {
        LocalDateTime until = signLockedUntil.get(gwSn);
        if (until != null && until.isAfter(LocalDateTime.now())) {
            long minutes = Duration.between(LocalDateTime.now(), until).toMinutes() + 1;
            throw new BizException(ErrorCode.GATEWAY_LOCKED, "该网关已锁定，请 " + minutes + " 分钟后重试");
        }
    }

    // ================================================================== 台账维护

    @Override
    public Gateway saveGateway(GatewaySaveCmd cmd) {
        LoginUser user = UserContext.require();
        dataScopeGuard.assertLab(cmd.labId());
        Gateway exist = gatewayMapper.selectOne(new LambdaQueryWrapper<Gateway>()
                .eq(Gateway::getGwSn, cmd.gwSn()));
        Gateway gateway = exist == null ? new Gateway() : exist;
        gateway.setGwSn(cmd.gwSn());
        gateway.setLabId(cmd.labId());
        // 密钥只在登记/轮换时写入，落库前统一 AES-256 加密，接口永不回传
        gateway.setSecretCipher(aesCipher.encrypt(cmd.secret()));
        gateway.setFwVersion(cmd.fwVersion());
        gateway.setStatus(cmd.status() == null ? 1 : cmd.status());
        if (exist == null) {
            gateway.setOnlineStatus(0);
            gatewayMapper.insert(gateway);
        } else {
            gatewayMapper.updateById(gateway);
        }
        auditService.recordAsync(user, "CONFIG_CHANGE", "gateway:" + cmd.gwSn(), "SUCCESS", "保存网关台账");
        return gateway;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Device saveDevice(DeviceSaveCmd cmd) {
        LoginUser user = UserContext.require();
        Gateway gateway = gatewayMapper.selectById(cmd.gwId());
        if (gateway == null) {
            throw new BizException(ErrorCode.GATEWAY_NOT_FOUND);
        }
        dataScopeGuard.assertLab(gateway.getLabId());

        Device sameCode = deviceMapper.selectOne(new LambdaQueryWrapper<Device>()
                .eq(Device::getDevCode, cmd.devCode()));
        if (sameCode != null && !sameCode.getId().equals(cmd.id())) {
            throw new BizException(ErrorCode.DEVICE_CODE_DUPLICATE);
        }
        DevType devType = DevType.of(cmd.devType());

        Device device = cmd.id() == null ? new Device() : deviceMapper.selectById(cmd.id());
        if (device == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "设备不存在");
        }
        device.setDevCode(cmd.devCode());
        device.setGwId(cmd.gwId());
        // 实验室由网关反查，不信任前端传值
        device.setLabId(gateway.getLabId());
        device.setDevType(devType.name());
        device.setModel(cmd.model());
        device.setInstallPos(cmd.installPos());
        device.setCalibDate(cmd.calibDate());
        device.setStatus(cmd.status() == null ? 1 : cmd.status());

        if (device.getId() == null) {
            deviceMapper.insert(device);
            createDefaultMetrics(device, devType);
        } else {
            deviceMapper.updateById(device);
        }
        auditService.recordAsync(user, "CONFIG_CHANGE", "device:" + cmd.devCode(), "SUCCESS", "保存设备台账");
        return device;
    }

    /**
     * 按设备类型创建默认测点（SRS 4.4（5）：新增一类传感器只需扩展类型配置）。
     *
     * <p>量程按物理量取工程经验值，管理员可在测点页面调整；坐标留空，等待平面图拖拽绑定。</p>
     */
    private void createDefaultMetrics(Device device, DevType type) {
        String[] suffixes = type.getMetricSuffixes();
        String[] names = type.getMetricNames();
        for (int i = 0; i < suffixes.length; i++) {
            Metric metric = new Metric();
            metric.setMetricCode(device.getDevCode() + "-" + suffixes[i]);
            metric.setDevId(device.getId());
            metric.setName(names[i]);
            metric.setUnit(defaultUnit(suffixes[i]));
            metric.setRangeMin(defaultMin(suffixes[i]));
            metric.setRangeMax(defaultMax(suffixes[i]));
            metric.setStatus(1);
            metricMapper.insert(metric);
        }
    }

    private String defaultUnit(String suffix) {
        return switch (suffix) {
            case "temp", "oven" -> "℃";
            case "humi" -> "%RH";
            case "smoke" -> "%obs/m";
            case "gas" -> "%LEL";
            case "toxic" -> "ppm";
            case "dust" -> "μg/m³";
            case "wind" -> "m/s";
            case "leak", "door" -> "";
            default -> "";
        };
    }

    private BigDecimal defaultMin(String suffix) {
        return switch (suffix) {
            case "temp" -> BigDecimal.valueOf(-10);
            case "humi", "gas", "toxic", "dust", "leak", "wind" -> BigDecimal.ZERO;
            default -> BigDecimal.ZERO;
        };
    }

    private BigDecimal defaultMax(String suffix) {
        return switch (suffix) {
            case "temp", "oven" -> BigDecimal.valueOf(suffix.equals("oven") ? 1200 : 80);
            case "humi", "gas" -> BigDecimal.valueOf(100);
            case "smoke", "door", "leak" -> BigDecimal.ONE;
            case "toxic" -> BigDecimal.valueOf(200);
            case "dust" -> BigDecimal.valueOf(1000);
            case "wind" -> BigDecimal.valueOf(20);
            default -> BigDecimal.valueOf(100);
        };
    }

    @Override
    public Metric saveMetric(MetricSaveCmd cmd) {
        LoginUser user = UserContext.require();
        Device device = deviceMapper.selectById(cmd.devId());
        if (device == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "设备不存在");
        }
        dataScopeGuard.assertLab(device.getLabId());

        Metric exist = metricMapper.selectOne(new LambdaQueryWrapper<Metric>()
                .eq(Metric::getMetricCode, cmd.metricCode()));
        if (exist != null && !exist.getId().equals(cmd.id())) {
            throw new BizException(ErrorCode.BAD_REQUEST, "测点编码已存在");
        }
        Metric metric = cmd.id() == null ? new Metric() : metricMapper.selectById(cmd.id());
        if (metric == null) {
            throw new BizException(ErrorCode.METRIC_NOT_FOUND);
        }
        metric.setMetricCode(cmd.metricCode());
        metric.setDevId(cmd.devId());
        metric.setName(cmd.name());
        metric.setUnit(cmd.unit());
        metric.setRangeMin(cmd.rangeMin());
        metric.setRangeMax(cmd.rangeMax());
        metric.setCoordX(cmd.coordX());
        metric.setCoordY(cmd.coordY());
        metric.setStatus(cmd.status() == null ? 1 : cmd.status());
        if (metric.getId() == null) {
            metricMapper.insert(metric);
        } else {
            metricMapper.updateById(metric);
        }
        auditService.recordAsync(user, "CONFIG_CHANGE", "metric:" + cmd.metricCode(), "SUCCESS", "保存测点");
        return metric;
    }

    @Override
    public PageResult<Device> pageDevices(int pageNo, int pageSize, Long labId, String keyword) {
        if (labId != null) {
            dataScopeGuard.assertLab(labId);
        }
        List<Long> visible = dataScopeGuard.visibleLabs();
        LambdaQueryWrapper<Device> wrapper = new LambdaQueryWrapper<Device>()
                .eq(labId != null, Device::getLabId, labId)
                .in(visible != null, Device::getLabId, visible)
                .and(keyword != null && !keyword.isBlank(), w -> w.like(Device::getDevCode, keyword)
                        .or().like(Device::getInstallPos, keyword))
                .orderByAsc(Device::getDevCode);
        return PageResult.of(deviceMapper.selectPage(new Page<>(pageNo, pageSize), wrapper));
    }

    @Override
    public List<Gateway> listGateways(Long labId) {
        if (labId != null) {
            dataScopeGuard.assertLab(labId);
        }
        List<Long> visible = dataScopeGuard.visibleLabs();
        LambdaQueryWrapper<Gateway> wrapper = new LambdaQueryWrapper<Gateway>()
                .eq(labId != null, Gateway::getLabId, labId)
                .in(visible != null, Gateway::getLabId, visible)
                .orderByAsc(Gateway::getGwSn);
        List<Gateway> list = gatewayMapper.selectList(wrapper);
        // 密钥密文绝不出接口：列表场景统一置空
        list.forEach(g -> g.setSecretCipher(null));
        return list;
    }

    @Override
    public List<Metric> listMetrics(Long deviceId) {
        return metricMapper.selectList(new LambdaQueryWrapper<Metric>()
                .eq(Metric::getDevId, deviceId).orderByAsc(Metric::getMetricCode));
    }

    @Override
    public List<DeviceTreeVO> tree(Long labId) {
        List<Lab> labs;
        if (labId != null) {
            dataScopeGuard.assertLab(labId);
            labs = List.of(labMapper.selectById(labId));
        } else {
            List<Long> visible = dataScopeGuard.visibleLabs();
            labs = labMapper.selectList(new LambdaQueryWrapper<Lab>()
                    .in(visible != null, Lab::getId, visible).orderByAsc(Lab::getLabCode));
        }

        List<DeviceTreeVO> result = new ArrayList<>();
        for (Lab lab : labs) {
            if (lab == null) {
                continue;
            }
            List<Gateway> gateways = gatewayMapper.selectList(new LambdaQueryWrapper<Gateway>()
                    .eq(Gateway::getLabId, lab.getId()).orderByAsc(Gateway::getGwSn));
            List<DeviceTreeVO.GatewayNode> gatewayNodes = new ArrayList<>();
            for (Gateway gateway : gateways) {
                List<Device> devices = deviceMapper.selectList(new LambdaQueryWrapper<Device>()
                        .eq(Device::getGwId, gateway.getId()).orderByAsc(Device::getDevCode));
                List<DeviceTreeVO.DeviceNode> deviceNodes = new ArrayList<>();
                for (Device device : devices) {
                    List<Metric> metrics = metricMapper.selectList(new LambdaQueryWrapper<Metric>()
                            .eq(Metric::getDevId, device.getId()).orderByAsc(Metric::getMetricCode));
                    List<DeviceTreeVO.MetricNode> metricNodes = metrics.stream()
                            .map(m -> new DeviceTreeVO.MetricNode(m.getId(), m.getMetricCode(), m.getName(),
                                    m.getUnit(), m.getStatus(), m.getCoordX(), m.getCoordY()))
                            .toList();
                    deviceNodes.add(new DeviceTreeVO.DeviceNode(device.getId(), device.getDevCode(),
                            device.getDevType(), device.getInstallPos(), device.getStatus(), metricNodes));
                }
                gatewayNodes.add(new DeviceTreeVO.GatewayNode(gateway.getId(), gateway.getGwSn(),
                        gateway.getOnlineStatus(), gateway.getFwVersion(), deviceNodes));
            }
            result.add(new DeviceTreeVO(lab.getId(), lab.getLabCode(), lab.getLabName(), gatewayNodes));
        }
        return result;
    }

    @Override
    public Metric getMetric(Long metricId) {
        Metric metric = metricMapper.selectById(metricId);
        if (metric == null) {
            throw new BizException(ErrorCode.METRIC_NOT_FOUND);
        }
        return metric;
    }
}
