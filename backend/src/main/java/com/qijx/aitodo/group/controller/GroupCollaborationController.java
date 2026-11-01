package com.qijx.aitodo.group.controller;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import com.qijx.aitodo.group.dto.CollaborationPageResponse;
import com.qijx.aitodo.group.service.GroupCollaborationService;

@RestController
@RequestMapping("/api/group-collaborations")
public class GroupCollaborationController {
    private final GroupCollaborationService service;

    public GroupCollaborationController(GroupCollaborationService service) {
        this.service = service;
    }

    @GetMapping("/me")
    public CollaborationPageResponse listMine(@AuthenticationPrincipal Long userId,
            @RequestParam(defaultValue = "1") long page, @RequestParam(defaultValue = "20") long size) {
        return service.listMine(userId, page, size);
    }
}
