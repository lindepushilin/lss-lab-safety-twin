package com.hjc.lss.service;

import com.hjc.lss.domain.dto.AlarmHandleCmd;
import com.hjc.lss.domain.entity.Alarm;

/**
 * 告警确认与处置闭环（FR-M03-005、FR-M03-006）。
 *
 * <p>状态机（SRS 4.3（6））：{@code 待确认 → 处置中 → 已关闭}，只允许单向流转；
 * 状态变更用“按条件更新”实现乐观锁，避免两个巡检员同时确认产生两条处置记录。</p>
 */
public interface AlarmHandleService {

    /** 确认告警：待确认 → 处置中，记录确认人与确认时间（UC-M03-006 步骤 1） */
    void confirm(Long alarmId);

    /**
     * 关闭告警：填写处置结果与说明后置为已关闭，并生成处置记录（UC-M03-006 步骤 2—5）。
     *
     * @return 关闭后的告警
     */
    Alarm close(AlarmHandleCmd cmd);
}
