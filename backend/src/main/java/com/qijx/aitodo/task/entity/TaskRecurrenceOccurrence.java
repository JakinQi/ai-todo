package com.qijx.aitodo.task.entity;

import java.time.LocalDate;
import java.time.LocalDateTime;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

@Data
@TableName("task_recurrence_occurrences")
public class TaskRecurrenceOccurrence {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long ruleId;
    private LocalDate occurrenceDate;
    private Long taskId;
    private LocalDateTime createdAt;
}
