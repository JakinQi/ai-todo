package com.qijx.aitodo.task.controller;

import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import com.qijx.aitodo.task.dto.*;
import com.qijx.aitodo.task.service.TaskRecurrenceService;
import jakarta.validation.Valid;

@RestController
public class TaskRecurrenceController {
    private final TaskRecurrenceService recurrences;

    public TaskRecurrenceController(TaskRecurrenceService recurrences) {
        this.recurrences = recurrences;
    }

    @PostMapping("/api/task-recurrences")
    @ResponseStatus(HttpStatus.CREATED)
    public TaskRecurrenceCreateResponse create(@AuthenticationPrincipal Long userId,
            @Valid @RequestBody TaskRecurrenceRequest request) {
        return recurrences.create(userId, request);
    }

    @GetMapping("/api/task-recurrences")
    public List<TaskRecurrenceResponse> list(@AuthenticationPrincipal Long userId) {
        return recurrences.list(userId);
    }

    @GetMapping("/api/task-recurrences/{id}")
    public TaskRecurrenceResponse get(@AuthenticationPrincipal Long userId, @PathVariable Long id) {
        return recurrences.get(userId, id);
    }

    @PatchMapping("/api/task-recurrences/{id}")
    public TaskRecurrenceResponse update(@AuthenticationPrincipal Long userId, @PathVariable Long id,
            @Valid @RequestBody TaskRecurrenceRequest request) {
        return recurrences.update(userId, id, request);
    }

    @PatchMapping("/api/task-recurrences/{id}/status")
    public TaskRecurrenceResponse updateStatus(@AuthenticationPrincipal Long userId, @PathVariable Long id,
            @Valid @RequestBody TaskRecurrenceStatusRequest request) {
        return recurrences.updateStatus(userId, id, request.getStatus());
    }

    @PostMapping("/api/tasks/{taskId}/recurrence")
    @ResponseStatus(HttpStatus.CREATED)
    public TaskRecurrenceCreateResponse attach(@AuthenticationPrincipal Long userId, @PathVariable Long taskId,
            @Valid @RequestBody TaskRecurrenceRequest request) {
        return recurrences.attach(userId, taskId, request);
    }
}
