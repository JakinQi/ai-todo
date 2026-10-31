package com.qijx.aitodo.group.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;

public record GroupTaskStepUpdateRequest(@Size(max = 100) String title,
                                        @Min(0) Integer stepOrder) {}
