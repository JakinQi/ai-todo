package com.qijx.aitodo.task.dto;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

import com.fasterxml.jackson.annotation.JsonFormat;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

@Data
public class TaskRecurrenceRequest {
    @NotBlank
    @Size(max = 100)
    private String title;
    @Size(max = 100)
    private String description;
    private String priority;
    @Size(max = 100)
    private List<@NotBlank @Size(max = 100) String> stepTitles;
    @NotBlank
    private String frequency;
    private List<Integer> weekdays;
    private Integer monthDay;
    @NotNull
    private LocalDate startDate;
    @JsonFormat(pattern = "HH:mm")
    private LocalTime dueTime;
    private LocalDate endDate;
}
