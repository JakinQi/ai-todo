package com.qijx.aitodo.group.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

public record GroupTransferRequest(@NotNull @Positive Long recipientId) {}
