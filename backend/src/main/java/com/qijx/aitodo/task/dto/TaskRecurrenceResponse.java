package com.qijx.aitodo.task.dto;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import com.fasterxml.jackson.annotation.JsonFormat;
import lombok.Data;

@Data
public class TaskRecurrenceResponse {
    private Long id;
    private String title;
    private String description;
    private String priority;
    private List<String> stepTitles;
    private String frequency;
    private List<Integer> weekdays;
    private Integer monthDay;
    private LocalDate startDate;
    @JsonFormat(pattern = "HH:mm")
    private LocalTime dueTime;
    private LocalDate endDate;
    private String status;
    private String label;
}
