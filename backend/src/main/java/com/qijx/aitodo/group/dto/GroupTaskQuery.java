package com.qijx.aitodo.group.dto;

import lombok.Data;

@Data
public class GroupTaskQuery {
    private String keyword;
    private String status;
    private String assigneeFilter = "ALL";
    private Long assigneeId;
    private String sortBy = "CREATED_AT";
    private String sortDirection = "DESC";
}
