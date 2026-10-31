package com.qijx.aitodo.group.controller;

import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import jakarta.validation.Valid;
import com.qijx.aitodo.group.dto.*;
import com.qijx.aitodo.group.service.GroupTaskStepService;

@RestController
@RequestMapping("/api/groups/{groupId}/tasks/{taskId}/steps")
public class GroupTaskStepController {
    private final GroupTaskStepService service;

    public GroupTaskStepController(GroupTaskStepService service) {
        this.service = service;
    }

    @GetMapping
    public List<GroupTaskStepResponse> list(@AuthenticationPrincipal Long userId,
            @PathVariable Long groupId, @PathVariable Long taskId) {
        return service.list(userId, groupId, taskId);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public GroupTaskStepResponse create(@AuthenticationPrincipal Long userId,
            @PathVariable Long groupId, @PathVariable Long taskId,
            @Valid @RequestBody GroupTaskStepCreateRequest request) {
        return service.create(userId, groupId, taskId, request);
    }

    @PatchMapping("/{stepId}")
    public GroupTaskStepResponse update(@AuthenticationPrincipal Long userId,
            @PathVariable Long groupId, @PathVariable Long taskId, @PathVariable Long stepId,
            @Valid @RequestBody GroupTaskStepUpdateRequest request) {
        return service.update(userId, groupId, taskId, stepId, request);
    }

    @PatchMapping("/{stepId}/assignee")
    public GroupTaskStepResponse assign(@AuthenticationPrincipal Long userId,
            @PathVariable Long groupId, @PathVariable Long taskId, @PathVariable Long stepId,
            @Valid @RequestBody GroupTaskAssigneeUpdateRequest request) {
        return service.assign(userId, groupId, taskId, stepId, request);
    }

    @PatchMapping("/{stepId}/completed")
    public GroupTaskStepResponse complete(@AuthenticationPrincipal Long userId,
            @PathVariable Long groupId, @PathVariable Long taskId, @PathVariable Long stepId,
            @Valid @RequestBody GroupTaskStepStatusRequest request) {
        return service.complete(userId, groupId, taskId, stepId, request);
    }

    @DeleteMapping("/{stepId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@AuthenticationPrincipal Long userId, @PathVariable Long groupId,
            @PathVariable Long taskId, @PathVariable Long stepId) {
        service.delete(userId, groupId, taskId, stepId);
    }
}
