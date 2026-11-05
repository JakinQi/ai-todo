package com.qijx.aitodo.today.controller;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import com.qijx.aitodo.today.dto.TodayResponse;
import com.qijx.aitodo.today.service.TodayService;

@RestController
@RequestMapping("/api/today")
public class TodayController {
    private final TodayService today;

    public TodayController(TodayService today) {
        this.today = today;
    }

    @GetMapping
    public TodayResponse list(@AuthenticationPrincipal Long userId) {
        return today.list(userId);
    }

    @PutMapping("/items/{kind}/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void add(@AuthenticationPrincipal Long userId, @PathVariable String kind, @PathVariable Long id) {
        today.add(userId, kind, id);
    }

    @DeleteMapping("/items/{kind}/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void remove(@AuthenticationPrincipal Long userId, @PathVariable String kind, @PathVariable Long id) {
        today.remove(userId, kind, id);
    }
}
