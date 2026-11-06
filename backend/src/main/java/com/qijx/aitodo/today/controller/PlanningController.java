package com.qijx.aitodo.today.controller;

import java.time.LocalDate;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import com.qijx.aitodo.today.dto.SevenDayResponse;
import com.qijx.aitodo.today.service.PlanningService;
import com.qijx.aitodo.today.service.TodayService;

@RestController
@RequestMapping("/api/planning")
public class PlanningController {
    private final PlanningService planning;
    private final TodayService today;

    public PlanningController(PlanningService planning, TodayService today) {
        this.planning = planning;
        this.today = today;
    }

    @GetMapping("/week")
    public SevenDayResponse list(@AuthenticationPrincipal Long userId) {
        return planning.list(userId);
    }

    @PutMapping("/days/{date}/items/{kind}/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void add(@AuthenticationPrincipal Long userId,
            @PathVariable @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
            @PathVariable String kind, @PathVariable Long id) {
        today.add(userId, date, kind, id);
    }

    @DeleteMapping("/days/{date}/items/{kind}/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void remove(@AuthenticationPrincipal Long userId,
            @PathVariable @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
            @PathVariable String kind, @PathVariable Long id) {
        today.remove(userId, date, kind, id);
    }
}
