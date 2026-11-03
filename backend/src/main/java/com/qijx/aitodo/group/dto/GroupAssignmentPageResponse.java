package com.qijx.aitodo.group.dto;

import java.util.List;

public record GroupAssignmentPageResponse(List<GroupAssignmentItemResponse> records,
        long page, long size, long total, long pages) {
}
