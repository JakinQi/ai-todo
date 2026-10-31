package com.qijx.aitodo.group.dto;

import java.time.LocalDateTime;
import lombok.Data;

@Data
public class GroupTaskStepResponse {
    private Long id;
    private Long groupTaskId;
    private Long creatorId;
    private String creatorName;
    private Long assigneeId;
    private String assigneeName;
    private boolean assigneeLeft;
    private String title;
    private Boolean completed;
    private Integer stepOrder;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
