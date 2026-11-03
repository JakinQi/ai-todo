package com.qijx.aitodo.group.dto;

import java.util.List;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;

public record GroupAssignmentBatchRequest(
        @NotNull @Positive Long assigneeId,
        @NotEmpty @Size(max = 100) List<@NotNull @Valid Item> items) {
    public record Item(@NotNull @Pattern(regexp = "TASK|STEP") String kind,
            @NotNull @Positive Long id, @Positive Long expectedAssigneeId) {
    }
}
