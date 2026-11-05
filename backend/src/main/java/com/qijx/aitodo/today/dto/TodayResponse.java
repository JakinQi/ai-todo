package com.qijx.aitodo.today.dto;

import java.time.LocalDate;
import java.util.List;

public record TodayResponse(LocalDate date, long total, long completed, long remaining,
        List<TodayItemResponse> records) {
}
