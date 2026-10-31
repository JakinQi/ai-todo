package com.qijx.aitodo.group.mapper;

import java.util.List;
import org.apache.ibatis.annotations.*;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.qijx.aitodo.group.entity.GroupTaskStep;
import com.qijx.aitodo.group.dto.GroupTaskStepResponse;

@Mapper
public interface GroupTaskStepMapper extends BaseMapper<GroupTaskStep> {
    @Select("""
        SELECT step.*, creator.username AS creator_name, assignee.username AS assignee_name,
               (step.assignee_id IS NOT NULL AND NOT EXISTS (
                   SELECT 1 FROM task_group_members m
                   WHERE m.group_id = task.group_id AND m.user_id = step.assignee_id
                       AND m.status = 'ACTIVE'
               )) AS assignee_left
        FROM group_task_steps step
        JOIN group_tasks task ON task.id = step.group_task_id
        JOIN users creator ON creator.id = step.creator_id
        LEFT JOIN users assignee ON assignee.id = step.assignee_id
        WHERE task.group_id = #{groupId} AND task.id = #{taskId}
        ORDER BY step.step_order, step.id
        """)
    List<GroupTaskStepResponse> selectResponses(@Param("groupId") Long groupId,
                                              @Param("taskId") Long taskId);
}
