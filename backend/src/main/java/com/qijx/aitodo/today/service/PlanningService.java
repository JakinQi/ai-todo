package com.qijx.aitodo.today.service;

import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import com.qijx.aitodo.task.dto.TaskRecurrencePreview;
import com.qijx.aitodo.task.service.TaskRecurrenceService;
import com.qijx.aitodo.today.dto.*;

@Service
public class PlanningService {
    private final TodayService today;
    private final TaskRecurrenceService recurrences;
    private final Clock clock;

    public PlanningService(TodayService today, TaskRecurrenceService recurrences, Clock clock) {
        this.today = today;
        this.recurrences = recurrences;
        this.clock = clock;
    }

    // Real instances and their preview exclusions must come from the same database snapshot.
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public SevenDayResponse list(Long userId) {
        LocalDate start = LocalDate.now(clock);
        LocalDate end = start.plusDays(6);
        List<TaskRecurrencePreview> previews = recurrences.preview(userId, start, end);
        List<SevenDayResponse.Day> days = new ArrayList<>();
        for (LocalDate date = start; !date.isAfter(end); date = date.plusDays(1)) {
            TodayResponse actual = today.listForDate(userId, date);
            List<TodayItemResponse> records = new ArrayList<>(actual.records());
            long count = 0;
            for (TaskRecurrencePreview preview : previews) {
                if (!date.equals(preview.occurrenceDate())) {
                    continue;
                }
                TodayItemResponse item = new TodayItemResponse();
                item.setKind("PERSONAL");
                item.setTitle(preview.title());
                item.setTaskTitle(preview.title());
                item.setPriority(preview.priority());
                item.setDueAt(preview.dueAt());
                item.setCategory("RECURRENCE");
                item.setPreview(true);
                item.setRecurrenceRuleId(preview.ruleId());
                item.setRecurrenceLabel(preview.label());
                item.setOccurrenceDate(date);
                records.add(item);
                count++;
            }
            days.add(new SevenDayResponse.Day(date, actual.total(), actual.completed(),
                actual.remaining(), count, records));
        }
        return new SevenDayResponse(start, end, days);
    }
}
