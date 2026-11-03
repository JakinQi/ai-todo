package com.qijx.aitodo.group.dto;

import java.time.LocalDateTime;
import lombok.Data;

@Data
public class GroupAssignmentItemResponse {
    private Long id;
    private String kind;
    private Long groupId;
    private Long taskId;
    private String taskTitle;
    private String title;
    private Long assigneeId;
    private String assigneeName;
    private String assignmentStatus;
    private String status;
    private String taskStatus;
    private LocalDateTime updatedAt;
}
