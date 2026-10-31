package com.qijx.aitodo.group.dto;

import java.time.LocalDateTime;

import lombok.Data;

@Data
public class GroupResponse {
    private Long id;

    private String name;

    private String description;

    private Long ownerId;

    private Long creatorId;

    private String currentUserRole;

    private String status;

    private LocalDateTime archivedAt;

    private LocalDateTime createdAt;

    private LocalDateTime updatedAt;
}
