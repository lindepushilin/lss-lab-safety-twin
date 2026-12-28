package com.hjc.lss.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.hjc.lss.domain.entity.Lab;
import com.hjc.lss.mapper.LabMapper;
import com.hjc.lss.security.DataScopeGuard;
import java.util.List;
import org.springframework.stereotype.Service;

/**
 * 实验室查询服务。
 *
 * <p>只做“按数据权限列出实验室”这一件事：大屏、看板、规则页、用户授权页都需要
 * 一份“这个人能看哪些实验室”的列表，集中在这里避免各页面各写一套过滤逻辑
 * （写两套就一定会有一套漏掉数据权限）。</p>
 */
@Service
public class LabService {

    private final LabMapper labMapper;
    private final DataScopeGuard dataScopeGuard;

    public LabService(LabMapper labMapper, DataScopeGuard dataScopeGuard) {
        this.labMapper = labMapper;
        this.dataScopeGuard = dataScopeGuard;
    }

    /** 当前用户可见的实验室，按风险等级降序（高风险实验室排前面，便于值班关注） */
    public List<Lab> list() {
        List<Long> visible = dataScopeGuard.visibleLabs();
        return labMapper.selectList(new LambdaQueryWrapper<Lab>()
                .in(visible != null, Lab::getId, visible)
                .eq(Lab::getStatus, 1)
                .orderByDesc(Lab::getRiskLevel)
                .orderByAsc(Lab::getLabCode));
    }

    /** 按 ID 取实验室；不存在返回 null，由调用方决定如何提示 */
    public Lab get(Long labId) {
        dataScopeGuard.assertLab(labId);
        return labMapper.selectById(labId);
    }
}
