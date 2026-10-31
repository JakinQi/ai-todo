package com.qijx.aitodo.group.dto;

import jakarta.validation.constraints.NotNull;

public record GroupTaskStepStatusRequest(@NotNull Boolean completed) {}
