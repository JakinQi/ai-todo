package com.qijx.aitodo.task.service;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;
import java.util.HashSet;
import java.util.Set;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.qijx.aitodo.task.dto.*;
import com.qijx.aitodo.task.entity.*;
import com.qijx.aitodo.task.mapper.*;

@Service
public class TaskRecurrenceService {
    private final TaskRecurrenceRuleMapper rules;
    private final TaskRecurrenceStepMapper templates;
    private final TaskRecurrenceOccurrenceMapper occurrences;
    private final TaskMapper tasks;
    private final TaskStepMapper steps;
    private final TaskService taskService;
    private final Clock clock;

    public TaskRecurrenceService(TaskRecurrenceRuleMapper rules, TaskRecurrenceStepMapper templates,
            TaskRecurrenceOccurrenceMapper occurrences, TaskMapper tasks, TaskStepMapper steps,
            TaskService taskService, Clock clock) {
        this.rules = rules;
        this.templates = templates;
        this.occurrences = occurrences;
        this.tasks = tasks;
        this.steps = steps;
        this.taskService = taskService;
        this.clock = clock;
    }

    /** Creates the authenticated user's template and, if eligible, one TODO instance. */
    @Transactional
    public TaskRecurrenceCreateResponse create(Long userId, TaskRecurrenceRequest request) {
        TaskRecurrenceRule rule = insertRule(userId, request);
        // Even first generation uses the rule-row lock; all entry points share this boundary.
        rule = rules.selectForUpdate(rule.getId());
        TaskResponse task = generateLocked(rule);
        return new TaskRecurrenceCreateResponse(toResponse(rule), task);
    }

    /** Lists only this user's templates, including paused and terminal rules. */
    public List<TaskRecurrenceResponse> list(Long userId) {
        return rules.selectList(new LambdaQueryWrapper<TaskRecurrenceRule>()
            .eq(TaskRecurrenceRule::getUserId, userId).orderByDesc(TaskRecurrenceRule::getId))
            .stream().map(this::toResponse).toList();
    }

    public TaskRecurrenceResponse get(Long userId, Long ruleId) {
        return toResponse(requireOwned(rules.selectById(ruleId), userId));
    }

    /** Read-only projection: never reserves a period or creates a future task. */
    public List<TaskRecurrencePreview> preview(Long userId, LocalDate start, LocalDate end) {
        if (start == null || end == null || end.isBefore(start) || end.isAfter(start.plusDays(6))) {
            throw badRequest("周期预览范围必须在7天以内");
        }
        List<TaskRecurrenceRule> active = rules.selectList(new LambdaQueryWrapper<TaskRecurrenceRule>()
            .eq(TaskRecurrenceRule::getUserId, userId).eq(TaskRecurrenceRule::getStatus, "ACTIVE")
            .le(TaskRecurrenceRule::getStartDate, end)
            .and(query -> query.isNull(TaskRecurrenceRule::getEndDate)
                .or().ge(TaskRecurrenceRule::getEndDate, start))
            .orderByAsc(TaskRecurrenceRule::getId));
        if (active.isEmpty()) {
            return List.of();
        }
        List<Long> ruleIds = active.stream().map(TaskRecurrenceRule::getId).toList();
        Set<String> reserved = new HashSet<>();
        for (TaskRecurrenceOccurrence occurrence : occurrences.selectList(
                new LambdaQueryWrapper<TaskRecurrenceOccurrence>()
                    .in(TaskRecurrenceOccurrence::getRuleId, ruleIds)
                    .between(TaskRecurrenceOccurrence::getOccurrenceDate, start, end))) {
            // A deleted instance still owns its period through the durable ledger.
            reserved.add(occurrence.getRuleId() + ":" + occurrence.getOccurrenceDate());
        }
        List<TaskRecurrencePreview> result = new ArrayList<>();
        for (TaskRecurrenceRule rule : active) {
            for (LocalDate date = start; !date.isAfter(end); date = date.plusDays(1)) {
                if (!date.equals(latestEligibleDate(rule, date))
                        || reserved.contains(rule.getId() + ":" + date)) {
                    continue;
                }
                LocalDateTime dueAt = null;
                if (rule.getDueTime() != null) {
                    dueAt = date.atTime(rule.getDueTime());
                }
                result.add(new TaskRecurrencePreview(rule.getId(), date, rule.getTitle(),
                    rule.getPriority(), dueAt, label(rule)));
            }
        }
        return result;
    }

    /** Replaces the full future template, never modifying already-created tasks or steps. */
    @Transactional
    public TaskRecurrenceResponse update(Long userId, Long ruleId, TaskRecurrenceRequest request) {
        TaskRecurrenceRule rule = requireOwned(rules.selectForUpdate(ruleId), userId);
        requireEditable(rule);
        applyTemplate(rule, request);
        rule.setEligibleFrom(LocalDate.now(clock));
        rule.setUpdatedAt(LocalDateTime.now(clock));
        if (hasEnded(rule)) {
            rule.setStatus("STOPPED");
        }
        rules.update(null, new LambdaUpdateWrapper<TaskRecurrenceRule>()
            .eq(TaskRecurrenceRule::getId, ruleId)
            .set(TaskRecurrenceRule::getTitle, rule.getTitle())
            .set(TaskRecurrenceRule::getDescription, rule.getDescription())
            .set(TaskRecurrenceRule::getPriority, rule.getPriority())
            .set(TaskRecurrenceRule::getFrequency, rule.getFrequency())
            .set(TaskRecurrenceRule::getWeekdayMask, rule.getWeekdayMask())
            .set(TaskRecurrenceRule::getMonthDay, rule.getMonthDay())
            .set(TaskRecurrenceRule::getStartDate, rule.getStartDate())
            .set(TaskRecurrenceRule::getDueTime, rule.getDueTime())
            .set(TaskRecurrenceRule::getEndDate, rule.getEndDate())
            .set(TaskRecurrenceRule::getStatus, rule.getStatus())
            .set(TaskRecurrenceRule::getEligibleFrom, rule.getEligibleFrom())
            .set(TaskRecurrenceRule::getUpdatedAt, rule.getUpdatedAt()));
        templates.delete(new LambdaQueryWrapper<TaskRecurrenceStep>().eq(TaskRecurrenceStep::getRuleId, ruleId));
        insertSteps(ruleId, request.getStepTitles());
        return toResponse(rule);
    }

    /** Changes status under the generation lock; resuming skips every earlier date. */
    @Transactional
    public TaskRecurrenceResponse updateStatus(Long userId, Long ruleId, String status) {
        TaskRecurrenceRule rule = requireOwned(rules.selectForUpdate(ruleId), userId);
        if (status == null || !List.of("ACTIVE", "PAUSED", "STOPPED").contains(status)) {
            throw badRequest("\u72b6\u6001\u5fc5\u987b\u4e3a ACTIVE\u3001PAUSED \u6216 STOPPED");
        }
        if ("STOPPED".equals(rule.getStatus())) {
            if (!"STOPPED".equals(status)) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "\u5df2\u505c\u6b62\u7684\u91cd\u590d\u89c4\u5219\u4e0d\u80fd\u6062\u590d");
            }
            return toResponse(rule);
        }
        boolean resuming = "PAUSED".equals(rule.getStatus()) && "ACTIVE".equals(status);
        rule.setStatus(status);
        if (resuming) {
            rule.setEligibleFrom(LocalDate.now(clock));
        }
        if (hasEnded(rule)) {
            rule.setStatus("STOPPED");
        }
        rule.setUpdatedAt(LocalDateTime.now(clock));
        rules.updateById(rule);
        if (resuming) {
            generateLocked(rule);
        }
        return toResponse(rule);
    }

    /** Links an unchanged ordinary task and reserves today's latest eligible period, if any. */
    @Transactional
    public TaskRecurrenceCreateResponse attach(Long userId, Long taskId, TaskRecurrenceRequest request) {
        Task task = tasks.selectOwnedForUpdate(userId, taskId);
        if (task == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "\u4efb\u52a1\u4e0d\u5b58\u5728");
        }
        if (task.getRecurrenceRuleId() != null) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "\u4efb\u52a1\u5df2\u5173\u8054\u91cd\u590d\u89c4\u5219");
        }
        TaskRecurrenceRule rule = insertRule(userId, request);
        rule = rules.selectForUpdate(rule.getId());
        LocalDate date = null;
        if (hasEnded(rule)) {
            rule.setStatus("STOPPED");
            rules.updateById(rule);
        } else {
            date = latestEligibleDate(rule, LocalDate.now(clock));
        }
        String label = label(rule);
        tasks.update(null, new LambdaUpdateWrapper<Task>()
            .eq(Task::getId, taskId).eq(Task::getUserId, userId)
            .set(Task::getRecurrenceRuleId, rule.getId())
            .set(Task::getOccurrenceDate, date).set(Task::getRecurrenceLabel, label));
        if (date != null) {
            reserveOccurrence(rule.getId(), date, taskId);
        }
        return new TaskRecurrenceCreateResponse(toResponse(rule), taskService.getMyTask(userId, taskId));
    }

    /** Called once per rule by the scheduler through the transactional Spring proxy. */
    @Transactional
    public TaskResponse generateDueOccurrence(Long ruleId) {
        TaskRecurrenceRule rule = rules.selectForUpdate(ruleId);
        if (rule == null) {
            return null;
        }
        return generateLocked(rule);
    }

    private TaskResponse generateLocked(TaskRecurrenceRule rule) {
        if ("STOPPED".equals(rule.getStatus())) {
            return null;
        }
        if (hasEnded(rule)) {
            rule.setStatus("STOPPED");
            rule.setUpdatedAt(LocalDateTime.now(clock));
            rules.updateById(rule);
            return null;
        }
        if (!"ACTIVE".equals(rule.getStatus())) {
            return null;
        }
        LocalDate date = latestEligibleDate(rule, LocalDate.now(clock));
        if (date == null || occurrences.selectCount(new LambdaQueryWrapper<TaskRecurrenceOccurrence>()
                .eq(TaskRecurrenceOccurrence::getRuleId, rule.getId())
                .eq(TaskRecurrenceOccurrence::getOccurrenceDate, date)) > 0) {
            return null;
        }

        TaskCreateRequest request = new TaskCreateRequest();
        request.setTitle(rule.getTitle());
        request.setDescription(rule.getDescription());
        request.setPriority(rule.getPriority());
        if (rule.getDueTime() != null) {
            request.setDueAt(date.atTime(rule.getDueTime()));
        }
        // Reuses ordinary creation, including its best-effort Redis stats invalidation.
        TaskResponse task = taskService.createTask(rule.getUserId(), request);
        tasks.update(null, new LambdaUpdateWrapper<Task>().eq(Task::getId, task.getId())
            .set(Task::getRecurrenceRuleId, rule.getId()).set(Task::getOccurrenceDate, date)
            .set(Task::getRecurrenceLabel, label(rule)));
        LocalDateTime now = LocalDateTime.now(clock);
        for (TaskRecurrenceStep template : templateSteps(rule.getId())) {
            TaskStep step = new TaskStep();
            step.setTaskId(task.getId());
            step.setTitle(template.getTitle());
            step.setCompleted(false);
            step.setCreatedAt(now);
            step.setUpdatedAt(now);
            steps.insert(step);
        }
        reserveOccurrence(rule.getId(), date, task.getId());
        return taskService.getMyTask(rule.getUserId(), task.getId());
    }

    private TaskRecurrenceRule insertRule(Long userId, TaskRecurrenceRequest request) {
        TaskRecurrenceRule rule = new TaskRecurrenceRule();
        rule.setUserId(userId);
        applyTemplate(rule, request);
        rule.setStatus("ACTIVE");
        rule.setEligibleFrom(rule.getStartDate());
        LocalDateTime now = LocalDateTime.now(clock);
        rule.setCreatedAt(now);
        rule.setUpdatedAt(now);
        rules.insert(rule);
        insertSteps(rule.getId(), request.getStepTitles());
        return rule;
    }

    private void applyTemplate(TaskRecurrenceRule rule, TaskRecurrenceRequest request) {
        if (request.getTitle() == null || request.getTitle().isBlank() || request.getTitle().length() > 100) {
            throw badRequest("\u6807\u9898\u4e0d\u80fd\u4e3a\u7a7a\u4e14\u4e0d\u80fd\u8d85\u8fc7100\u4e2a\u5b57\u7b26");
        }
        if (request.getDescription() != null && request.getDescription().length() > 100) {
            throw badRequest("\u4efb\u52a1\u63cf\u8ff0\u4e0d\u80fd\u8d85\u8fc7100\u4e2a\u5b57\u7b26");
        }
        String priority = request.getPriority();
        if (priority == null || priority.isBlank()) {
            priority = "MEDIUM";
        }
        if (!List.of("LOW", "MEDIUM", "HIGH").contains(priority)) {
            throw badRequest("\u4efb\u52a1\u4f18\u5148\u7ea7\u6709\u8bef");
        }
        String frequency = request.getFrequency();
        if (frequency == null || !List.of("DAILY", "WEEKLY", "MONTHLY", "CUSTOM_WEEKDAYS").contains(frequency)) {
            throw badRequest("\u91cd\u590d\u9891\u7387\u6709\u8bef");
        }
        if (request.getStartDate() == null || (request.getEndDate() != null
                && request.getEndDate().isBefore(request.getStartDate()))) {
            throw badRequest("\u5f00\u59cb\u65e5\u671f\u4e0d\u80fd\u4e3a\u7a7a\uff0c\u7ed3\u675f\u65e5\u671f\u4e0d\u80fd\u65e9\u4e8e\u5f00\u59cb\u65e5\u671f");
        }
        int mask = 0;
        if ("WEEKLY".equals(frequency) || "CUSTOM_WEEKDAYS".equals(frequency)) {
            List<Integer> weekdays = request.getWeekdays();
            if (weekdays == null || weekdays.isEmpty() || ("WEEKLY".equals(frequency) && weekdays.size() != 1)) {
                throw badRequest("\u6bcf\u5468\u91cd\u590d\u9700\u9009\u62e9\u4e00\u5929\uff0c\u81ea\u5b9a\u4e49\u91cd\u590d\u81f3\u5c11\u9009\u62e9\u4e00\u5929");
            }
            for (Integer weekday : weekdays) {
                if (weekday == null || weekday < 1 || weekday > 7) {
                    throw badRequest("\u661f\u671f\u5fc5\u987b\u4e3a1\u52307\u7684\u6574\u6570");
                }
                int bit = 1 << (weekday - 1);
                if ((mask & bit) != 0) {
                    throw badRequest("\u661f\u671f\u4e0d\u80fd\u91cd\u590d\u9009\u62e9");
                }
                mask |= bit;
            }
        }
        rule.setMonthDay(null);
        if ("MONTHLY".equals(frequency)) {
            if (request.getMonthDay() == null || request.getMonthDay() < 1 || request.getMonthDay() > 31) {
                throw badRequest("\u6bcf\u6708\u91cd\u590d\u65e5\u671f\u5fc5\u987b\u57281\u523031\u4e4b\u95f4");
            }
            rule.setMonthDay(request.getMonthDay());
        }
        if (request.getDueTime() != null && (request.getDueTime().getSecond() != 0 || request.getDueTime().getNano() != 0)) {
            throw badRequest("\u622a\u6b62\u65f6\u95f4\u5fc5\u987b\u7cbe\u786e\u5230\u5206\u949f");
        }
        List<String> titles = request.getStepTitles();
        if (titles != null) {
            if (titles.size() > 100) {
                throw badRequest("\u91cd\u590d\u4efb\u52a1\u6a21\u677f\u6700\u591a\u5305\u542b100\u4e2a\u6b65\u9aa4");
            }
            for (String title : titles) {
                if (title == null || title.isBlank() || title.length() > 100) {
                    throw badRequest("\u6b65\u9aa4\u6807\u9898\u4e0d\u80fd\u4e3a\u7a7a\u4e14\u4e0d\u80fd\u8d85\u8fc7100\u4e2a\u5b57\u7b26");
                }
            }
        }
        rule.setTitle(request.getTitle().trim());
        rule.setDescription(request.getDescription());
        rule.setPriority(priority);
        rule.setFrequency(frequency);
        rule.setWeekdayMask(mask);
        rule.setStartDate(request.getStartDate());
        rule.setDueTime(request.getDueTime());
        rule.setEndDate(request.getEndDate());
    }

    // Computes only the latest due period, not a history of missed periods.
    static LocalDate latestEligibleDate(TaskRecurrenceRule rule, LocalDate today) {
        LocalDate floor = rule.getStartDate();
        if (rule.getEligibleFrom() != null && rule.getEligibleFrom().isAfter(floor)) {
            floor = rule.getEligibleFrom();
        }
        if (today.isBefore(floor)) {
            return null;
        }
        LocalDate date = today;
        if ("MONTHLY".equals(rule.getFrequency())) {
            YearMonth month = YearMonth.from(today);
            date = month.atDay(Math.min(rule.getMonthDay(), month.lengthOfMonth()));
            if (date.isAfter(today)) {
                month = month.minusMonths(1);
                date = month.atDay(Math.min(rule.getMonthDay(), month.lengthOfMonth()));
            }
        } else if (!"DAILY".equals(rule.getFrequency())) {
            for (int offset = 0; offset < 7; offset++) {
                date = today.minusDays(offset);
                if ((rule.getWeekdayMask() & (1 << (date.getDayOfWeek().getValue() - 1))) != 0) {
                    break;
                }
            }
        }
        if (date.isBefore(floor) || (rule.getEndDate() != null && date.isAfter(rule.getEndDate()))) {
            return null;
        }
        return date;
    }

    private boolean hasEnded(TaskRecurrenceRule rule) {
        return rule.getEndDate() != null && LocalDate.now(clock).isAfter(rule.getEndDate());
    }

    private void requireEditable(TaskRecurrenceRule rule) {
        if ("STOPPED".equals(rule.getStatus()) || hasEnded(rule)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "\u5df2\u505c\u6b62\u6216\u5df2\u7ed3\u675f\u7684\u91cd\u590d\u89c4\u5219\u4e0d\u80fd\u7f16\u8f91");
        }
    }

    private TaskRecurrenceRule requireOwned(TaskRecurrenceRule rule, Long userId) {
        if (rule == null || !rule.getUserId().equals(userId)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "\u91cd\u590d\u89c4\u5219\u4e0d\u5b58\u5728");
        }
        return rule;
    }

    private void reserveOccurrence(Long ruleId, LocalDate date, Long taskId) {
        TaskRecurrenceOccurrence occurrence = new TaskRecurrenceOccurrence();
        occurrence.setRuleId(ruleId);
        occurrence.setOccurrenceDate(date);
        occurrence.setTaskId(taskId);
        occurrence.setCreatedAt(LocalDateTime.now(clock));
        occurrences.insert(occurrence);
    }

    private void insertSteps(Long ruleId, List<String> titles) {
        if (titles == null) {
            return;
        }
        for (int position = 0; position < titles.size(); position++) {
            TaskRecurrenceStep step = new TaskRecurrenceStep();
            step.setRuleId(ruleId);
            step.setPosition(position);
            step.setTitle(titles.get(position).trim());
            templates.insert(step);
        }
    }

    private List<TaskRecurrenceStep> templateSteps(Long ruleId) {
        return templates.selectList(new LambdaQueryWrapper<TaskRecurrenceStep>()
            .eq(TaskRecurrenceStep::getRuleId, ruleId).orderByAsc(TaskRecurrenceStep::getPosition));
    }

    private List<Integer> weekdays(TaskRecurrenceRule rule) {
        List<Integer> result = new ArrayList<>();
        for (int day = 1; day <= 7; day++) {
            if ((rule.getWeekdayMask() & (1 << (day - 1))) != 0) {
                result.add(day);
            }
        }
        return result;
    }

    private String label(TaskRecurrenceRule rule) {
        if ("DAILY".equals(rule.getFrequency())) {
            return "\u6bcf\u5929\u91cd\u590d";
        }
        if ("MONTHLY".equals(rule.getFrequency())) {
            return "\u6bcf\u6708" + rule.getMonthDay() + "\u65e5";
        }
        List<String> names = List.of("\u4e00", "\u4e8c", "\u4e09", "\u56db", "\u4e94", "\u516d", "\u65e5");
        List<String> days = weekdays(rule).stream().map(day -> names.get(day - 1)).toList();
        return "\u6bcf\u5468" + String.join("\u3001", days);
    }

    private TaskRecurrenceResponse toResponse(TaskRecurrenceRule rule) {
        TaskRecurrenceResponse response = new TaskRecurrenceResponse();
        response.setId(rule.getId());
        response.setTitle(rule.getTitle());
        response.setDescription(rule.getDescription());
        response.setPriority(rule.getPriority());
        response.setStepTitles(templateSteps(rule.getId()).stream().map(TaskRecurrenceStep::getTitle).toList());
        response.setFrequency(rule.getFrequency());
        response.setWeekdays(weekdays(rule));
        response.setMonthDay(rule.getMonthDay());
        response.setStartDate(rule.getStartDate());
        response.setDueTime(rule.getDueTime());
        response.setEndDate(rule.getEndDate());
        response.setStatus(rule.getStatus());
        response.setLabel(label(rule));
        return response;
    }

    private ResponseStatusException badRequest(String message) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }
}
