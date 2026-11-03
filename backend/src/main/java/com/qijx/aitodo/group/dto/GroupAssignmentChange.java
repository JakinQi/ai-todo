package com.qijx.aitodo.group.dto;

// Internal snapshot shared by normal assignment, batch assignment and membership recovery.
public record GroupAssignmentChange(String kind, Long id, Long taskId, String taskTitle,
        String title, Long previousAssigneeId, Long assigneeId, boolean restored) {
}
