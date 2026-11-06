package com.qijx.aitodo.group.dto;

import jakarta.validation.constraints.Size;

public record GroupTaskDependencyRequest(@Size(max = 200) String reason) {}
