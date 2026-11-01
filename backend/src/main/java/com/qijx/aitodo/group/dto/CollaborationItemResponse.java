package com.qijx.aitodo.group.dto;

import java.time.LocalDateTime;
import lombok.Data;

@Data
public class CollaborationItemResponse {
    private Long id;
    private String kind;
    private Long groupId;
    private String groupName;
    private Long taskId;
    private String taskTitle;
    private String title;
    private String status;
    private String taskStatus;
    private String priority;
    private LocalDateTime dueAt;
}
