package com.qijx.aitodo.today.dto;

import java.time.LocalDateTime;
import java.time.LocalDate;
import lombok.Data;

@Data
public class TodayItemResponse {
    private Long id;
    private String kind;
    private Long groupId;
    private String groupName;
    private Long taskId;
    private String taskTitle;
    private String title;
    private String status;
    private String priority;
    private LocalDateTime dueAt;
    private String category;
    private boolean manual;
    private Long recurrenceRuleId;
    private String recurrenceLabel;
    private LocalDate occurrenceDate;
    private boolean preview;
}
