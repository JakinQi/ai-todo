package com.qijx.aitodo.group.controller;

import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import com.qijx.aitodo.group.dto.*;
import com.qijx.aitodo.group.service.GroupTaskDependencyService;

@RestController
@RequestMapping("/api/groups/{groupId}/tasks/{taskId}/dependencies")
public class GroupTaskDependencyController {
    private final GroupTaskDependencyService dependencies;

    public GroupTaskDependencyController(GroupTaskDependencyService dependencies) {
        this.dependencies = dependencies;
    }

    @GetMapping
    public GroupTaskDependencyResponse get(@AuthenticationPrincipal Long userId,
            @PathVariable Long groupId, @PathVariable Long taskId) {
        return dependencies.get(userId, groupId, taskId);
    }

    @PutMapping("/{prerequisiteId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void put(@AuthenticationPrincipal Long userId, @PathVariable Long groupId,
            @PathVariable Long taskId, @PathVariable Long prerequisiteId,
            @Valid @RequestBody GroupTaskDependencyRequest request) {
        dependencies.put(userId, groupId, taskId, prerequisiteId, request.reason());
    }

    @DeleteMapping("/{prerequisiteId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void remove(@AuthenticationPrincipal Long userId, @PathVariable Long groupId,
            @PathVariable Long taskId, @PathVariable Long prerequisiteId) {
        dependencies.remove(userId, groupId, taskId, prerequisiteId);
    }
}
