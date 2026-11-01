package com.qijx.aitodo.group.dto;

import jakarta.validation.constraints.Size;

public record GroupUpdateRequest(@Size(max = 100) String name,
                                 @Size(max = 500) String description) {}
