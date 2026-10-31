package com.qijx.aitodo.group.dto;

import jakarta.validation.constraints.*;
import lombok.Data;

@Data
public class GroupTaskStepCreateRequest {
    @NotBlank
    @Size(max = 100)
    private String title;
    @Positive
    private Long assigneeId;
    @NotNull
    @Min(0)
    private Integer stepOrder;
}
