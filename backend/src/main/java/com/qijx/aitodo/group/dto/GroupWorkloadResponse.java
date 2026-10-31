package com.qijx.aitodo.group.dto;

import java.time.LocalDateTime;
import java.util.List;

public record GroupWorkloadResponse(
    Long groupId, Long userId, String snapshot,
    List<TaskItem> tasks, List<StepItem> steps
) {
    public record TaskItem(Long id, String title, String status, LocalDateTime updatedAt) {}
    public record StepItem(Long id, Long taskId, String taskTitle, String title,
                           LocalDateTime updatedAt) {}
}
