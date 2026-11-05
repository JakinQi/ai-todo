package com.qijx.aitodo.task.mapper;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.qijx.aitodo.task.entity.TaskRecurrenceRule;

@Mapper
public interface TaskRecurrenceRuleMapper extends BaseMapper<TaskRecurrenceRule> {
    @Select("SELECT * FROM task_recurrence_rules WHERE id = #{id} FOR UPDATE")
    TaskRecurrenceRule selectForUpdate(@Param("id") Long id);
}
