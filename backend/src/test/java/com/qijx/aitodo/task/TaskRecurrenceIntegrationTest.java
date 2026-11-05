package com.qijx.aitodo.task;

import static org.junit.jupiter.api.Assertions.*;

import java.time.*;
import java.util.List;
import java.util.concurrent.*;
import javax.sql.DataSource;

import org.h2.jdbcx.JdbcDataSource;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mybatis.spring.annotation.MapperScan;
import org.apache.ibatis.session.SqlSessionFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.*;
import org.springframework.core.io.FileSystemResource;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.EnableTransactionManagement;
import org.springframework.web.server.ResponseStatusException;

import com.baomidou.mybatisplus.extension.spring.MybatisSqlSessionFactoryBean;
import com.qijx.aitodo.common.config.MybatisPlusConfig;
import com.qijx.aitodo.common.config.TaskTimeConfig;
import com.qijx.aitodo.task.dto.*;
import com.qijx.aitodo.task.mapper.TaskMapper;
import com.qijx.aitodo.task.service.TaskRecurrenceScheduler;
import com.qijx.aitodo.task.service.TaskRecurrenceService;
import com.qijx.aitodo.task.service.TaskService;

@SpringJUnitConfig(TaskRecurrenceIntegrationTest.Config.class)
class TaskRecurrenceIntegrationTest {
    @EnableTransactionManagement
    @MapperScan("com.qijx.aitodo.task.mapper")
    @Import({MybatisPlusConfig.class, TaskTimeConfig.class, TaskService.class, TaskRecurrenceService.class})
    static class Config {
        @Bean
        @Primary
        TestClock fixedClock() {
            return new TestClock();
        }

        @Bean
        DataSource dataSource() {
            JdbcDataSource source = new JdbcDataSource();
            source.setURL("jdbc:h2:mem:task_recurrence;MODE=MySQL;DB_CLOSE_DELAY=-1;DATABASE_TO_LOWER=TRUE;LOCK_TIMEOUT=10000");
            new ResourceDatabasePopulator(new FileSystemResource("database/schema.sql")).execute(source);
            return source;
        }

        @Bean
        SqlSessionFactory sqlSessionFactory(DataSource source,
                com.baomidou.mybatisplus.extension.plugins.MybatisPlusInterceptor interceptor) throws Exception {
            MybatisSqlSessionFactoryBean factory = new MybatisSqlSessionFactoryBean();
            factory.setDataSource(source);
            factory.setPlugins(interceptor);
            return factory.getObject();
        }

        @Bean
        PlatformTransactionManager transactionManager(DataSource source) {
            return new DataSourceTransactionManager(source);
        }

        @Bean
        JdbcTemplate jdbcTemplate(DataSource source) {
            return new JdbcTemplate(source);
        }

        @Bean
        StringRedisTemplate unavailableRedis() {
            return new StringRedisTemplate() {
                @Override
                public void afterPropertiesSet() {
                    // This stub never creates a real Redis connection.
                }

                @Override
                public Boolean delete(String key) {
                    throw new DataAccessResourceFailureException("Redis intentionally unavailable in recurrence tests");
                }
            };
        }
    }

    static class TestClock extends Clock {
        private volatile Instant now = Instant.parse("2026-11-04T02:00:00Z");

        void at(String dateTime) {
            now = LocalDateTime.parse(dateTime).atZone(getZone()).toInstant();
        }

        @Override
        public ZoneId getZone() {
            return ZoneId.of("Asia/Shanghai");
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return Clock.fixed(now, zone);
        }

        @Override
        public Instant instant() {
            return now;
        }
    }

    @Autowired TaskRecurrenceService recurrences;
    @Autowired TaskService tasks;
    @Autowired TaskMapper taskMapper;
    @Autowired JdbcTemplate jdbc;
    @Autowired TestClock clock;
    @Autowired org.springframework.context.ApplicationContext context;

    @BeforeEach
    void reset() {
        clock.at("2026-11-04T10:00:00");
        for (String table : List.of("today_plan_items", "task_recurrence_occurrences", "task_steps", "tasks",
                "task_recurrence_steps", "task_recurrence_rules", "users")) {
            jdbc.update("DELETE FROM " + table);
        }
        for (long id = 1; id <= 2; id++) {
            jdbc.update("INSERT INTO users(id,username,email,password_hash,created_at,updated_at) VALUES(?,?,?,?,CURRENT_TIMESTAMP,CURRENT_TIMESTAMP)",
                id, "recurrence" + id, "recurrence" + id + "@test.local", "hash");
        }
    }

    @Test
    void dailyCopiesAllStepsAndDeletedInstanceNeverRegenerates() {
        assertTrue(context.getBeansOfType(TaskRecurrenceScheduler.class).isEmpty());
        TaskRecurrenceRequest request = request("DAILY", "2020-01-01");
        request.setTitle("x".repeat(100));
        request.setStepTitles(java.util.stream.IntStream.range(0, 100).mapToObj(i -> "step " + i).toList());
        request.setDueTime(LocalTime.of(18, 30));
        var result = recurrences.create(1L, request);
        assertEquals("TODO", result.task().getStatus());
        assertEquals(LocalDate.of(2026, 11, 4), result.task().getOccurrenceDate());
        assertEquals(LocalDateTime.of(2026, 11, 4, 18, 30), result.task().getDueAt());
        assertEquals("\u6bcf\u5929\u91cd\u590d", result.task().getRecurrenceLabel());
        assertEquals(result.rule().getId(), result.task().getRecurrenceRuleId());
        assertEquals(100, count("task_steps"));
        assertNull(recurrences.generateDueOccurrence(result.rule().getId()));
        tasks.deleteTask(1L, result.task().getId());
        assertEquals(0, count("task_steps"));
        assertEquals(1, count("task_recurrence_occurrences"));
        assertNull(jdbc.queryForObject("SELECT task_id FROM task_recurrence_occurrences", Long.class));
        assertNull(recurrences.generateDueOccurrence(result.rule().getId()));
        clock.at("2026-11-08T00:01:00");
        assertEquals(LocalDate.of(2026, 11, 8), recurrences.generateDueOccurrence(result.rule().getId()).getOccurrenceDate());
        assertEquals(1, count("tasks"));
        assertEquals(2, count("task_recurrence_occurrences"));
    }

    @Test
    void futureAndMonthlyRulesUseLatestEligibleDateAndClampFebruary() {
        var future = recurrences.create(1L, request("DAILY", "2026-12-01"));
        assertNull(future.task());
        var weekly = request("WEEKLY", "2026-11-01");
        weekly.setWeekdays(List.of(1));
        var monday = recurrences.create(1L, weekly);
        assertEquals(LocalDate.of(2026, 11, 2), monday.task().getOccurrenceDate());
        assertNull(monday.task().getDueAt());
        assertEquals("\u6bcf\u5468\u4e00", monday.rule().getLabel());
        clock.at("2027-02-28T00:01:00");
        var monthly = request("MONTHLY", "2027-01-01");
        monthly.setMonthDay(31);
        var february = recurrences.create(1L, monthly);
        assertEquals(LocalDate.of(2027, 2, 28), february.task().getOccurrenceDate());
        clock.at("2027-03-01T10:00:00");
        assertNull(recurrences.generateDueOccurrence(february.rule().getId()));
        clock.at("2028-02-29T00:01:00");
        assertEquals(LocalDate.of(2028, 2, 29), recurrences.generateDueOccurrence(february.rule().getId()).getOccurrenceDate());
    }

    @Test
    void ruleEditsOnlyChangeFutureCopiesAndNeverReplayEarlierWeekday() {
        var original = recurrences.create(1L, request("DAILY", "2026-11-01"));
        var edit = request("WEEKLY", "2026-11-01");
        edit.setTitle("future template");
        edit.setWeekdays(List.of(1));
        edit.setStepTitles(List.of("new step"));
        recurrences.update(1L, original.rule().getId(), edit);
        assertNull(recurrences.generateDueOccurrence(original.rule().getId()));
        assertEquals("template", tasks.getMyTask(1L, original.task().getId()).getTitle());
        assertEquals("first", jdbc.queryForObject("SELECT title FROM task_steps WHERE task_id = ? ORDER BY id LIMIT 1",
            String.class, original.task().getId()));
        clock.at("2026-11-09T08:00:00");
        TaskResponse next = recurrences.generateDueOccurrence(original.rule().getId());
        assertEquals("future template", next.getTitle());
        assertEquals("\u6bcf\u5468\u4e00", next.getRecurrenceLabel());
        assertEquals("\u6bcf\u5929\u91cd\u590d", tasks.getMyTask(1L, original.task().getId()).getRecurrenceLabel());
        var sameDateEdit = request("CUSTOM_WEEKDAYS", "2026-11-01");
        sameDateEdit.setWeekdays(List.of(1, 3, 5));
        recurrences.update(1L, original.rule().getId(), sameDateEdit);
        assertNull(recurrences.generateDueOccurrence(original.rule().getId()));
        assertEquals(2, count("tasks"));
    }

    @Test
    void pausedDatesAreSkippedAndStoppedOrEndedRulesCannotGenerate() {
        var weekly = request("WEEKLY", "2026-11-01");
        weekly.setWeekdays(List.of(1));
        var rule = recurrences.create(1L, weekly).rule();
        recurrences.updateStatus(1L, rule.getId(), "PAUSED");
        clock.at("2026-11-11T10:00:00");
        assertNull(recurrences.generateDueOccurrence(rule.getId()));
        recurrences.updateStatus(1L, rule.getId(), "ACTIVE");
        assertNull(recurrences.generateDueOccurrence(rule.getId()));
        assertEquals(1, count("tasks"));
        clock.at("2026-11-16T00:00:01");
        assertNotNull(recurrences.generateDueOccurrence(rule.getId()));
        recurrences.updateStatus(1L, rule.getId(), "STOPPED");
        assertEquals(409, assertThrows(ResponseStatusException.class,
            () -> recurrences.updateStatus(1L, rule.getId(), "ACTIVE")).getStatusCode().value());
        assertNull(recurrences.generateDueOccurrence(rule.getId()));
        var ended = request("DAILY", "2026-11-01");
        ended.setEndDate(LocalDate.of(2026, 11, 10));
        var endedResult = recurrences.create(1L, ended);
        assertEquals("STOPPED", endedResult.rule().getStatus());
        assertNull(endedResult.task());
    }

    @Test
    void attachReservesCurrentPeriodWithoutChangingCurrentTaskOrSteps() {
        TaskCreateRequest ordinary = new TaskCreateRequest();
        ordinary.setTitle("ordinary");
        ordinary.setDueAt(LocalDateTime.of(2026, 12, 5, 16, 0));
        TaskResponse current = tasks.createTask(1L, ordinary);
        TaskStatusUpdateRequest done = new TaskStatusUpdateRequest();
        done.setStatus("DONE");
        tasks.updateTaskStatus(1L, current.getId(), done);
        var before = taskMapper.selectById(current.getId());
        var attached = recurrences.attach(1L, current.getId(), request("DAILY", "2026-11-01"));
        var after = taskMapper.selectById(current.getId());
        assertEquals(before.getTitle(), after.getTitle());
        assertEquals(before.getDueAt(), after.getDueAt());
        assertEquals(before.getStatus(), after.getStatus());
        assertEquals(before.getUpdatedAt(), after.getUpdatedAt());
        assertEquals(before.getCompletedAt(), after.getCompletedAt());
        assertEquals(LocalDate.of(2026, 11, 4), after.getOccurrenceDate());
        assertEquals(0, count("task_steps"));
        assertNull(recurrences.generateDueOccurrence(attached.rule().getId()));
        assertEquals(409, assertThrows(ResponseStatusException.class,
            () -> recurrences.attach(1L, current.getId(), request("DAILY", "2026-11-01"))).getStatusCode().value());
        TaskResponse futureTask = tasks.createTask(1L, ordinary);
        var future = recurrences.attach(1L, futureTask.getId(), request("DAILY", "2026-12-01"));
        assertNull(future.task().getOccurrenceDate());
        assertEquals(1, count("task_recurrence_occurrences"));
    }

    @Test
    void concurrentGenerationUsesOneDurableReservationAndOneSetOfSteps() throws Exception {
        var rule = recurrences.create(1L, request("DAILY", "2026-11-05")).rule();
        clock.at("2026-11-05T00:00:01");
        ExecutorService workers = Executors.newFixedThreadPool(6);
        CountDownLatch start = new CountDownLatch(1);
        try {
            List<Future<TaskResponse>> results = new java.util.ArrayList<>();
            for (int index = 0; index < 6; index++) {
                results.add(workers.submit(() -> {
                    assertTrue(start.await(5, TimeUnit.SECONDS));
                    return recurrences.generateDueOccurrence(rule.getId());
                }));
            }
            start.countDown();
            int generated = 0;
            for (Future<TaskResponse> result : results) {
                if (result.get(15, TimeUnit.SECONDS) != null) {
                    generated++;
                }
            }
            assertEquals(1, generated);
            assertEquals(1, count("tasks"));
            assertEquals(2, count("task_steps"));
            assertEquals(1, count("task_recurrence_occurrences"));
        } finally {
            workers.shutdownNow();
            assertTrue(workers.awaitTermination(5, TimeUnit.SECONDS));
        }
    }

    @Test
    void failedStepCopyRollsBackTaskAndSchedulerContinuesToNextRule() {
        var badRequest = request("DAILY", "2026-11-05");
        badRequest.setStepTitles(List.of("first", "reject-step"));
        var bad = recurrences.create(1L, badRequest).rule();
        var good = recurrences.create(1L, request("DAILY", "2026-11-05")).rule();
        jdbc.execute("ALTER TABLE task_steps ADD CONSTRAINT recurrence_test_reject_step CHECK (title <> 'reject-step')");
        try {
            clock.at("2026-11-05T00:00:01");
            assertThrows(RuntimeException.class, () -> recurrences.generateDueOccurrence(bad.getId()));
            assertEquals(0, count("tasks"));
            assertEquals(0, count("task_steps"));
            assertEquals(0, count("task_recurrence_occurrences"));
            var scheduler = new TaskRecurrenceScheduler(context.getBean(com.qijx.aitodo.task.mapper.TaskRecurrenceRuleMapper.class), recurrences);
            scheduler.onApplicationReady();
            assertEquals(1, count("tasks"));
            assertEquals(2, count("task_steps"));
            assertEquals(good.getId(), jdbc.queryForObject("SELECT rule_id FROM task_recurrence_occurrences", Long.class));
        } finally {
            jdbc.execute("ALTER TABLE task_steps DROP CONSTRAINT recurrence_test_reject_step");
        }
        assertNotNull(recurrences.generateDueOccurrence(bad.getId()));
        assertEquals(2, count("tasks"));
    }

    @Test
    void ownershipValidationAndNullableFullTemplateReplacementAreEnforced() {
        var request = request("MONTHLY", "2026-11-01");
        request.setMonthDay(4);
        request.setDescription("description");
        request.setDueTime(LocalTime.of(18, 30));
        request.setEndDate(LocalDate.of(2027, 1, 1));
        var rule = recurrences.create(1L, request).rule();
        assertTrue(recurrences.list(2L).isEmpty());
        assertEquals(404, assertThrows(ResponseStatusException.class,
            () -> recurrences.get(2L, rule.getId())).getStatusCode().value());
        assertEquals(404, assertThrows(ResponseStatusException.class,
            () -> recurrences.update(2L, rule.getId(), request)).getStatusCode().value());
        assertEquals(400, assertThrows(ResponseStatusException.class,
            () -> recurrences.updateStatus(1L, rule.getId(), null)).getStatusCode().value());
        var invalid = request("WEEKLY", "2026-11-01");
        invalid.setWeekdays(List.of(1, 3));
        assertEquals(400, assertThrows(ResponseStatusException.class,
            () -> recurrences.create(1L, invalid)).getStatusCode().value());
        invalid.setFrequency("CUSTOM_WEEKDAYS");
        invalid.setWeekdays(List.of(0));
        assertThrows(ResponseStatusException.class, () -> recurrences.create(1L, invalid));
        var replacement = request("DAILY", "2026-11-01");
        replacement.setStepTitles(List.of());
        recurrences.update(1L, rule.getId(), replacement);
        var persisted = recurrences.get(1L, rule.getId());
        assertNull(persisted.getDescription());
        assertNull(persisted.getDueTime());
        assertNull(persisted.getMonthDay());
        assertNull(persisted.getEndDate());
        assertTrue(persisted.getStepTitles().isEmpty());
        assertEquals(1, count("task_recurrence_rules"));
    }

    private TaskRecurrenceRequest request(String frequency, String startDate) {
        TaskRecurrenceRequest request = new TaskRecurrenceRequest();
        request.setTitle("template");
        request.setPriority("HIGH");
        request.setFrequency(frequency);
        request.setStartDate(LocalDate.parse(startDate));
        request.setStepTitles(List.of("first", "second"));
        return request;
    }

    private int count(String table) {
        return jdbc.queryForObject("SELECT COUNT(*) FROM " + table, Integer.class);
    }
}
