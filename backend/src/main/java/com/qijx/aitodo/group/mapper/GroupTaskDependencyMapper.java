package com.qijx.aitodo.group.mapper;

import org.apache.ibatis.annotations.*;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.qijx.aitodo.group.entity.GroupTaskDependency;

@Mapper
public interface GroupTaskDependencyMapper extends BaseMapper<GroupTaskDependency> {
    @Select("""
        SELECT COUNT(*) FROM group_task_dependencies d
        JOIN group_tasks prerequisite ON prerequisite.id = d.prerequisite_task_id
            AND prerequisite.group_id = d.group_id
        WHERE d.group_id = #{groupId} AND d.task_id = #{taskId} AND prerequisite.status != 'DONE'
        """)
    long countBlockers(@Param("groupId") Long groupId, @Param("taskId") Long taskId);
}
