package com.qijx.aitodo.group.controller;

import java.util.Map;
import jakarta.validation.Valid;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import com.qijx.aitodo.group.dto.*;
import com.qijx.aitodo.group.service.GroupAssignmentService;

@RestController
@RequestMapping("/api/groups/{groupId}/assignment-items")
public class GroupAssignmentController {
    private final GroupAssignmentService assignments;

    public GroupAssignmentController(GroupAssignmentService assignments) {
        this.assignments = assignments;
    }

    @GetMapping
    public GroupAssignmentPageResponse list(@AuthenticationPrincipal Long userId, @PathVariable Long groupId,
            @RequestParam(defaultValue = "ALL") String kind,
            @RequestParam(defaultValue = "ALL") String assignment,
            @RequestParam(defaultValue = "1") long page,
            @RequestParam(defaultValue = "20") long size) {
        return assignments.list(userId, groupId, kind, assignment, page, size);
    }

    @PatchMapping
    public Map<String, Integer> assign(@AuthenticationPrincipal Long userId, @PathVariable Long groupId,
            @Valid @RequestBody GroupAssignmentBatchRequest request) {
        return Map.of("updatedCount", assignments.assign(userId, groupId, request));
    }
}
