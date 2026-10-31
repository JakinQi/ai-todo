package com.qijx.aitodo.group.dto;

import java.util.List;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

public record GroupRecoveryRequest(
    @NotBlank String snapshot,
    @NotNull List<@NotNull @Positive Long> restoreTaskIds,
    @NotNull List<@NotNull @Positive Long> restoreStepIds
) {}
