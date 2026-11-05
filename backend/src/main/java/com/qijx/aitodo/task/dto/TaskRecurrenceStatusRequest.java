package com.qijx.aitodo.task.dto;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

@Data
public class TaskRecurrenceStatusRequest {
    @NotBlank
    private String status;
}
