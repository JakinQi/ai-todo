package com.qijx.aitodo.task.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

@Data
@TableName("task_recurrence_steps")
public class TaskRecurrenceStep {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long ruleId;
    private Integer position;
    private String title;
}
