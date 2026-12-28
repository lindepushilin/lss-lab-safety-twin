package com.hjc.lss.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.hjc.lss.common.api.ErrorCode;
import com.hjc.lss.common.exception.BizException;
import com.hjc.lss.domain.entity.Floor;
import com.hjc.lss.infrastructure.storage.FileStorage;
import com.hjc.lss.mapper.FloorMapper;
import com.hjc.lss.security.UserContext;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

/**
 * 楼层与实验室模型管理（FR-M04-001，SRS 5.3 {@code FloorServiceImpl.uploadPlan}）。
 *
 * <p>平面图是孪生大屏的底图：管理员上传后写入 {@code t_floor.plan_url}，
 * 测点坐标是相对该图的归一化坐标，因此换图只需重新上传，不需要改测点数据——
 * 前提是新图与旧图的空间布局一致，这一点在界面上以“配置说明”提示。</p>
 */
@Service
public class FloorService {

    private final FloorMapper floorMapper;
    private final FileStorage fileStorage;
    private final AuditService auditService;

    public FloorService(FloorMapper floorMapper, FileStorage fileStorage, AuditService auditService) {
        this.floorMapper = floorMapper;
        this.fileStorage = fileStorage;
        this.auditService = auditService;
    }

    /** 上传/替换楼层平面图，返回可访问地址 */
    public String uploadPlan(Long floorId, MultipartFile file) {
        Floor floor = floorMapper.selectById(floorId);
        if (floor == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "楼层不存在");
        }
        String url = fileStorage.save(file, "plan");
        Floor update = new Floor();
        update.setId(floorId);
        update.setPlanUrl(url);
        floorMapper.updateById(update);
        auditService.recordAsync(UserContext.require(), "CONFIG_CHANGE", "floor:" + floorId,
                "SUCCESS", "上传平面图 " + url);
        return url;
    }

    /** 楼层列表（按楼栋、层号排序），供大屏楼层选择器使用 */
    public List<Floor> listFloors() {
        return floorMapper.selectList(new LambdaQueryWrapper<Floor>()
                .orderByAsc(Floor::getBuilding).orderByAsc(Floor::getFloorNo));
    }

    /** 新增/修改楼层，scaleRatio 用于平面图与实际尺寸换算 */
    public Floor save(Floor floor) {
        if (floor.getId() == null) {
            floorMapper.insert(floor);
        } else {
            floorMapper.updateById(floor);
        }
        auditService.recordAsync(UserContext.require(), "CONFIG_CHANGE", "floor:" + floor.getId(),
                "SUCCESS", "保存楼层");
        return floor;
    }
}
