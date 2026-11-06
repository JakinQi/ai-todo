package com.qijx.aitodo.today.dto;

import java.time.LocalDate;
import java.util.List;

public record SevenDayResponse(LocalDate startDate, LocalDate endDate, List<Day> days) {
    public record Day(LocalDate date, long total, long completed, long remaining,
            long previewCount, List<TodayItemResponse> records) {}
}
