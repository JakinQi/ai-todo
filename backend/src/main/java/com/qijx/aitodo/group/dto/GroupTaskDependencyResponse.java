package com.qijx.aitodo.group.dto;

import java.util.List;

public record GroupTaskDependencyResponse(Long taskId, boolean blocked,
        List<Prerequisite> prerequisites, List<Dependent> dependents) {
    public record Prerequisite(Long taskId, String title, String status, boolean blocking, String reason) {}
    public record Dependent(Long taskId, String title, String status, int distance, boolean blocked) {}
}
