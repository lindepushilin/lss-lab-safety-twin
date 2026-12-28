package com.hjc.lss.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.hjc.lss.domain.entity.AlarmHandle;
import org.apache.ibatis.annotations.Mapper;

/**
 * 处置记录持久层。
 *
 * <p>继承 MyBatis-Plus 的 BaseMapper，单表增删改查无需手写 SQL；
 * 复杂统计（按实验室分组的告警汇总、处置时长均值等）在 service 层用
 * QueryWrapper/LambdaQueryWrapper 组装，超出单表能力时再补 XML。</p>
 */
@Mapper
public interface AlarmHandleMapper extends BaseMapper<AlarmHandle> {
}
