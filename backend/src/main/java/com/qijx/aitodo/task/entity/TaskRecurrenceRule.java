package com.qijx.aitodo.task.entity;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

@Data
@TableName("task_recurrence_rules")
public class TaskRecurrenceRule {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long userId;
    private String title;
    private String description;
    private String priority;
    private String frequency;
    private Integer weekdayMask;
    private Integer monthDay;
    private LocalDate startDate;
    private LocalTime dueTime;
    private LocalDate endDate;
    private String status;
    // On resume, dates before today must not be replayed, including after restart.
    private LocalDate eligibleFrom;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
