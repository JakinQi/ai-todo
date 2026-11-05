package com.qijx.aitodo.task.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.qijx.aitodo.task.entity.TaskRecurrenceRule;
import com.qijx.aitodo.task.mapper.TaskRecurrenceRuleMapper;

@Component
@EnableScheduling
@ConditionalOnProperty(name = "app.tasks.recurrence.scheduling-enabled", havingValue = "true", matchIfMissing = true)
public class TaskRecurrenceScheduler {
    private static final Logger LOGGER = LoggerFactory.getLogger(TaskRecurrenceScheduler.class);
    private final TaskRecurrenceRuleMapper rules;
    private final TaskRecurrenceService recurrences;

    public TaskRecurrenceScheduler(TaskRecurrenceRuleMapper rules, TaskRecurrenceService recurrences) {
        this.rules = rules;
        this.recurrences = recurrences;
    }

    @EventListener(ApplicationReadyEvent.class)
    public void onApplicationReady() {
        generateDueOccurrences();
    }

    @Scheduled(fixedDelayString = "${app.tasks.recurrence.interval-ms:60000}",
        initialDelayString = "${app.tasks.recurrence.interval-ms:60000}")
    public void generateDueOccurrences() {
        for (TaskRecurrenceRule rule : rules.selectList(new LambdaQueryWrapper<TaskRecurrenceRule>()
                .ne(TaskRecurrenceRule::getStatus, "STOPPED").orderByAsc(TaskRecurrenceRule::getId))) {
            try {
                recurrences.generateDueOccurrence(rule.getId());
            } catch (RuntimeException exception) {
                LOGGER.warn("Recurrence generation failed for rule {}", rule.getId(), exception);
            }
        }
    }
}
