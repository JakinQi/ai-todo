package com.qijx.aitodo.task.mapper;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Param;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;

import com.qijx.aitodo.task.entity.Task;

@Mapper
public interface TaskMapper extends BaseMapper<Task>{
    @Select("SELECT * FROM tasks WHERE id = #{taskId} AND user_id = #{userId} FOR UPDATE")
    Task selectOwnedForUpdate(@Param("userId") Long userId, @Param("taskId") Long taskId);
}
