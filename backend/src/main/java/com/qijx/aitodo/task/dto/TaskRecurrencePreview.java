package com.qijx.aitodo.task.dto;

import java.time.LocalDate;
import java.time.LocalDateTime;

public record TaskRecurrencePreview(Long ruleId, LocalDate occurrenceDate, String title,
        String priority, LocalDateTime dueAt, String label) {}
