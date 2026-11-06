package com.qijx.aitodo.group;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import javax.sql.DataSource;
import org.junit.jupiter.api.*;
import org.mybatis.spring.annotation.MapperScan;
import org.apache.ibatis.session.SqlSessionFactory;
import org.h2.jdbcx.JdbcDataSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.*;
import org.springframework.core.io.FileSystemResource;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.method.annotation.AuthenticationPrincipalArgumentResolver;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.EnableTransactionManagement;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;
import com.baomidou.mybatisplus.extension.spring.MybatisSqlSessionFactoryBean;
import com.qijx.aitodo.common.config.MybatisPlusConfig;
import com.qijx.aitodo.common.config.TaskTimeConfig;
import com.qijx.aitodo.group.dto.*;
import com.qijx.aitodo.group.mapper.GroupTaskMapper;
import com.qijx.aitodo.group.mapper.GroupTaskStepMapper;
import com.qijx.aitodo.group.service.*;
import com.qijx.aitodo.task.dto.TaskStatusUpdateRequest;
import com.qijx.aitodo.task.dto.TaskUpdateRequest;
import com.qijx.aitodo.task.dto.TaskRecurrenceRequest;
import com.qijx.aitodo.task.mapper.TaskMapper;
import com.qijx.aitodo.task.mapper.TaskStepMapper;
import com.qijx.aitodo.task.service.TaskService;
import com.qijx.aitodo.task.service.TaskRecurrenceService;
import com.qijx.aitodo.today.controller.TodayController;
import com.qijx.aitodo.today.controller.PlanningController;
import com.qijx.aitodo.today.dto.SevenDayResponse;
import com.qijx.aitodo.today.dto.TodayItemResponse;
import com.qijx.aitodo.today.dto.TodayResponse;
import com.qijx.aitodo.today.mapper.TodayPlanMapper;
import com.qijx.aitodo.today.service.TodayService;
import com.qijx.aitodo.today.service.PlanningService;

@SpringJUnitConfig(TodayIntegrationTest.Config.class)
class TodayIntegrationTest {
    private static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");
    private static final LocalDateTime NOW = LocalDateTime.of(2026, 11, 4, 0, 30);
    private static final List<String> KINDS = List.of("PERSONAL", "GROUP_TASK", "GROUP_STEP");

    // Lite configuration is intentional: the older group's component scan must not discover it.
    @EnableTransactionManagement
    @ComponentScan(basePackages = "com.qijx.aitodo.group", excludeFilters =
        @ComponentScan.Filter(type = FilterType.ASSIGNABLE_TYPE, classes = GroupLifecycleIntegrationTest.Config.class))
    @MapperScan({"com.qijx.aitodo.group.mapper", "com.qijx.aitodo.user.mapper",
        "com.qijx.aitodo.task.mapper", "com.qijx.aitodo.today.mapper"})
    @Import({MybatisPlusConfig.class, TaskTimeConfig.class, TodayService.class, TodayController.class,
        TaskRecurrenceService.class, PlanningService.class, PlanningController.class})
    static class Config {
        @Bean
        @Primary
        MutableClock todayClock() {
            return new MutableClock(NOW.atZone(ZONE).toInstant(), ZONE);
        }

        @Bean
        DataSource dataSource() {
            JdbcDataSource source = new JdbcDataSource();
            source.setURL("jdbc:h2:mem:today_integration;MODE=MySQL;DB_CLOSE_DELAY=-1;DATABASE_TO_LOWER=TRUE");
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
        TaskService personalTasks(TaskMapper tasks, TaskStepMapper steps) {
            var redis = new StringRedisTemplate() {
                @Override
                public Boolean delete(String key) {
                    return true;
                }
            };
            return new TaskService(tasks, redis, steps);
        }
    }

    static final class MutableClock extends Clock {
        private Instant instant;
        private final ZoneId zone;

        MutableClock(Instant instant, ZoneId zone) {
            this.instant = instant;
            this.zone = zone;
        }

        void set(LocalDateTime value) {
            instant = value.atZone(ZONE).toInstant();
        }

        @Override public ZoneId getZone() { return zone; }
        @Override public Clock withZone(ZoneId value) { return new MutableClock(instant, value); }
        @Override public Instant instant() { return instant; }
    }

    private record Work(String kind, long id, long taskId) {}

    @Autowired TodayService today;
    @Autowired TodayController controller;
    @Autowired PlanningService planning;
    @Autowired PlanningController planningController;
    @Autowired GroupService groups;
    @Autowired GroupTaskService tasks;
    @Autowired GroupTaskStepService steps;
    @Autowired GroupLifecycleService lifecycle;
    @Autowired GroupRejoinService rejoins;
    @Autowired GroupAccessService access;
    @Autowired TaskService personalTasks;
    @Autowired TaskRecurrenceService recurrences;
    @Autowired TaskMapper personalTaskMapper;
    @Autowired GroupTaskMapper groupTaskMapper;
    @Autowired GroupTaskStepMapper groupStepMapper;
    @Autowired TodayPlanMapper planMapper;
    @Autowired PlatformTransactionManager transactionManager;
    @Autowired JdbcTemplate jdbc;
    @Autowired MutableClock clock;
    private MockMvc mvc;
    private long groupId;
    private long sequence;

    @BeforeEach
    void setup() {
        clock.set(NOW);
        sequence = 100;
        for (String table : List.of("today_plan_items", "group_notifications", "group_ownership_transfers",
                "group_rejoin_requests", "task_group_invitations", "group_task_steps", "group_tasks",
                "task_group_members", "task_groups", "task_steps", "task_recurrence_occurrences", "tasks",
                "task_recurrence_steps", "task_recurrence_rules", "users")) {
            jdbc.update("DELETE FROM " + table);
        }
        for (long id = 1; id <= 5; id++) {
            jdbc.update("INSERT INTO users(id,username,email,password_hash,created_at,updated_at) VALUES(?,?,?,?,?,?)",
                id, "user" + id, "user" + id + "@test.local", "hash", NOW, NOW);
        }
        GroupCreateRequest request = new GroupCreateRequest();
        request.setName("today team");
        groupId = groups.createGroup(1L, request).getId();
        for (long user : List.of(3L, 4L)) {
            jdbc.update("INSERT INTO task_group_members(group_id,user_id,role,status,membership_version,joined_at) "
                + "VALUES(?,?,'MEMBER','ACTIVE',1,?)", groupId, user, NOW);
        }
        identity(3L);
        mvc = MockMvcBuilders.standaloneSetup(controller, planningController)
            .setCustomArgumentResolvers(new AuthenticationPrincipalArgumentResolver()).build();
    }

    @AfterEach
    void clearIdentity() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void getCombinesKindsAndCategoriesAndKeepsStepsIndependentOfDoneParent() throws Exception {
        Work overdue = work("PERSONAL", NOW.minusDays(1));
        Work exactNow = work("GROUP_TASK", NOW);
        Work step = work("GROUP_STEP", NOW.plusHours(2));
        jdbc.update("UPDATE group_tasks SET assignee_id=4,status='DONE',completed_at=? WHERE id=?",
            NOW.minusDays(1), step.taskId());
        Work manual = work("PERSONAL", NOW.plusDays(3));
        Work noDeadline = work("GROUP_TASK", null);
        today.add(3L, manual.kind(), manual.id());
        today.add(3L, noDeadline.kind(), noDeadline.id());
        work("PERSONAL", NOW.toLocalDate().plusDays(1).atStartOfDay());
        work("PERSONAL", null);
        assertCounts(5, 0, 5);
        assertEquals("OVERDUE", item(overdue).getCategory());
        assertEquals("TODAY", item(exactNow).getCategory());
        assertEquals("TODAY", item(step).getCategory());
        assertEquals("MANUAL", item(manual).getCategory());
        assertEquals("MANUAL", item(noDeadline).getCategory());
        assertFalse(item(overdue).isManual());
        assertTrue(item(manual).isManual());
        assertEquals(groupId, item(step).getGroupId());
        assertEquals(step.taskId(), item(step).getTaskId());
        assertEquals("today team", item(step).getGroupName());
        mvc.perform(get("/api/today")).andExpect(status().isOk())
            .andExpect(jsonPath("$", org.hamcrest.Matchers.aMapWithSize(5)))
            .andExpect(jsonPath("$.date").value("2026-11-04"))
            .andExpect(jsonPath("$.total").value(5)).andExpect(jsonPath("$.completed").value(0))
            .andExpect(jsonPath("$.remaining").value(5)).andExpect(jsonPath("$.records.length()").value(5));
    }

    @Test
    void undatedRecurringInstancesEnterTodayWithoutDeadlinesOrManualPlans() throws Exception {
        TaskRecurrenceRequest request = dailyRule();
        var created = recurrences.create(3L, request);
        Work work = new Work("PERSONAL", created.task().getId(), created.task().getId());
        assertCounts(1, 0, 1);
        assertEquals("RECURRENCE", item(work).getCategory());
        assertEquals(NOW.toLocalDate(), item(work).getOccurrenceDate());
        assertFalse(item(work).isManual());
        assertNull(personalTaskMapper.selectById(work.id()).getDueAt());
        assertEquals(0, planCount());
        mvc.perform(get("/api/today")).andExpect(status().isOk())
            .andExpect(jsonPath("$.records[0].category").value("RECURRENCE"))
            .andExpect(jsonPath("$.records[0].occurrenceDate").value("2026-11-04"));

        today.add(3L, work.kind(), work.id());
        assertCounts(1, 0, 1);
        today.remove(3L, work.kind(), work.id());
        assertCounts(1, 0, 1);
        completeThroughService(work, true);
        assertCounts(1, 1, 0);

        clock.set(NOW.plusDays(1));
        var next = recurrences.generateDueOccurrence(created.rule().getId());
        assertNotNull(next);
        assertNotEquals(work.id(), next.getId());
        assertNull(next.getDueAt());
        assertEquals("DONE", personalTaskMapper.selectById(work.id()).getStatus());
        assertCounts(1, 0, 1);
        assertEquals(next.getId(), today.list(3L).records().get(0).getId());
    }

    @Test
    void recurringDayIsIndependentOfEditedDeadlineAndRespectsDeadlineCategoryPriority() {
        var created = recurrences.create(3L, dailyRule());
        Work work = new Work("PERSONAL", created.task().getId(), created.task().getId());
        TaskUpdateRequest update = new TaskUpdateRequest();
        update.setDueAt(NOW.plusDays(3));
        personalTasks.updateTask(3L, work.id(), update);
        assertEquals("RECURRENCE", item(work).getCategory());
        assertEquals(NOW.plusDays(3), item(work).getDueAt());

        update.setDueAt(NOW.plusHours(2));
        personalTasks.updateTask(3L, work.id(), update);
        assertEquals("TODAY", item(work).getCategory());
        clock.set(NOW.plusHours(2).plusNanos(1));
        assertEquals("OVERDUE", item(work).getCategory());
        assertCounts(1, 0, 1);
    }

    @Test
    void undatedPastOccurrencesDoNotCarryOverAndOtherUsersInstancesStayPrivate() {
        var created = recurrences.create(3L, dailyRule());
        Work previous = new Work("PERSONAL", created.task().getId(), created.task().getId());
        clock.set(NOW.plusDays(1));
        assertCounts(0, 0, 0);
        assertEquals("TODO", personalTaskMapper.selectById(previous.id()).getStatus());
        today.add(3L, previous.kind(), previous.id());
        assertEquals("MANUAL", item(previous).getCategory());

        TaskRecurrenceRequest future = dailyRule();
        future.setStartDate(NOW.toLocalDate().plusDays(7));
        assertNull(recurrences.create(3L, future).task());
        recurrences.create(4L, dailyRule());
        assertCounts(1, 0, 1);
        assertEquals(1, today.list(4L).remaining());
    }

    @Test
    void completionCountsUseHalfOpenLocalDayAndExcludeIneligibleOrHistoricalWork() {
        LocalDateTime start = NOW.toLocalDate().atStartOfDay();
        LocalDateTime tomorrow = start.plusDays(1);
        for (String kind : KINDS) {
            for (LocalDateTime completedAt : List.of(start, tomorrow.minusSeconds(1),
                    start.minusSeconds(1), tomorrow)) {
                completed(work(kind, NOW.minusDays(2)), completedAt);
            }
            completed(work(kind, NOW.minusDays(2)), null);
            completed(work(kind, NOW.plusDays(3)), NOW);
            completed(work(kind, null), NOW);
            Work manual = work(kind, NOW.plusDays(3));
            today.add(3L, kind, manual.id());
            completed(manual, NOW);
        }
        assertCounts(9, 9, 0);
        assertTrue(today.list(3L).records().isEmpty());
    }

    @Test
    void manualPutDeduplicatesKindIdCollisionsAndDeleteOnlyRemovesOwnPlan() throws Exception {
        // The same numeric id in all three tables must remain three distinct items.
        List<Work> collision = List.of(insert("PERSONAL", 900L, NOW), insert("GROUP_TASK", 900L, NOW),
            insert("GROUP_STEP", 900L, NOW));
        var before = originState();
        for (Work work : collision) {
            String path = path(work);
            mvc.perform(put(path)).andExpect(status().isNoContent());
            mvc.perform(put(path)).andExpect(status().isNoContent());
            assertTrue(item(work).isManual());
        }
        assertCounts(3, 0, 3);
        assertEquals(3L, planCount());
        assertEquals(before, originState());
        identity(4L);
        for (Work work : collision) {
            mvc.perform(delete(path(work))).andExpect(status().isNoContent());
        }
        assertEquals(3L, planCount());
        identity(3L);
        for (Work work : collision) {
            mvc.perform(delete(path(work))).andExpect(status().isNoContent());
            mvc.perform(delete(path(work))).andExpect(status().isNoContent());
            assertFalse(item(work).isManual());
        }
        assertEquals(0L, planCount());
        assertCounts(3, 0, 3);
        assertEquals(before, originState());
    }

    @Test
    void endpointsEnforceScopeValidationCompletionAndArchiveRules() throws Exception {
        Work personal = work("PERSONAL", NOW);
        Work task = work("GROUP_TASK", NOW);
        Work step = work("GROUP_STEP", NOW);
        identity(4L);
        mvc.perform(put(path(personal))).andExpect(status().isNotFound());
        mvc.perform(put(path(task))).andExpect(status().isForbidden());
        mvc.perform(put(path(step))).andExpect(status().isForbidden());
        identity(5L);
        mvc.perform(put(path(task))).andExpect(status().isNotFound());
        mvc.perform(put(path(step))).andExpect(status().isNotFound());
        assertEquals(0, today.list(5L).total());
        identity(3L);
        for (String bad : List.of("INVALID/1", "personal/1", "PERSONAL/0", "GROUP_TASK/-1", "GROUP_STEP/text")) {
            mvc.perform(put("/api/today/items/" + bad)).andExpect(status().isBadRequest());
            mvc.perform(delete("/api/today/items/" + bad)).andExpect(status().isBadRequest());
        }
        for (String kind : KINDS) {
            mvc.perform(put("/api/today/items/" + kind + "/999999")).andExpect(status().isNotFound());
            Work done = work(kind, NOW);
            completed(done, NOW.minusDays(1));
            mvc.perform(put(path(done))).andExpect(status().isConflict());
        }
        jdbc.update("UPDATE group_tasks SET assignee_id=NULL WHERE id=?", task.id());
        mvc.perform(put(path(task))).andExpect(status().isForbidden());
        assertCounts(2, 0, 2);
        lifecycle.archive(1L, groupId);
        mvc.perform(put(path(task))).andExpect(status().isConflict());
        mvc.perform(put(path(step))).andExpect(status().isConflict());
        assertCounts(1, 0, 1);
        assertEquals(personal.id(), today.list(3L).records().get(0).getId());
        assertEquals(0L, planCount());
    }

    @Test
    void completionUsesInjectedClockPreservesTimestampOnEditsAndClearsItOnReopen() {
        Work personal = work("PERSONAL", NOW);
        Work task = work("GROUP_TASK", NOW);
        Work step = work("GROUP_STEP", NOW);
        List<Work> all = List.of(personal, task, step);
        for (Work work : all) {
            completeThroughService(work, true);
            assertEquals(NOW, completedAt(work));
        }
        assertCounts(3, 3, 0);
        clock.set(NOW.plusHours(1));
        TaskUpdateRequest edit = new TaskUpdateRequest();
        edit.setDescription("ordinary description edit");
        personalTasks.updateTask(3L, personal.id(), edit);
        GroupTaskUpdateRequest groupEdit = new GroupTaskUpdateRequest();
        groupEdit.setDescription("ordinary description edit");
        tasks.updateGroupTask(1L, groupId, task.id(), groupEdit);
        for (Work work : all) {
            completeThroughService(work, true);
            assertEquals(NOW, completedAt(work));
            completeThroughService(work, false);
            assertNull(completedAt(work));
        }
        assertCounts(3, 0, 3);
        for (Work work : all) {
            completeThroughService(work, true);
            assertEquals(NOW.plusHours(1), completedAt(work));
        }
        assertCounts(3, 3, 0);
    }

    @Test
    void addRechecksTaskAssignmentAndStepCompletionAfterWaitingForGroupLock() throws Exception {
        ExecutorService executor = Executors.newSingleThreadExecutor();
        try {
            for (String kind : List.of("GROUP_TASK", "GROUP_STEP")) {
                Work work = work(kind, NOW.plusDays(3));
                CountDownLatch initialRead = new CountDownLatch(1);
                GroupTaskMapper observedTasks = (GroupTaskMapper) Proxy.newProxyInstance(
                    GroupTaskMapper.class.getClassLoader(), new Class<?>[] {GroupTaskMapper.class},
                    (proxy, method, arguments) -> {
                        try {
                            Object result = method.invoke(groupTaskMapper, arguments);
                            if ("selectById".equals(method.getName())) {
                                initialRead.countDown();
                            }
                            return result;
                        } catch (InvocationTargetException exception) {
                            throw exception.getCause();
                        }
                    });
                TodayService observedToday = new TodayService(planMapper, personalTaskMapper,
                    observedTasks, groupStepMapper, access, clock);
                TransactionTemplate ownerTransaction = new TransactionTemplate(transactionManager);
                TransactionTemplate workerTransaction = new TransactionTemplate(transactionManager);
                ownerTransaction.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
                workerTransaction.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);

                Future<ResponseStatusException> attempt = ownerTransaction.execute(transaction -> {
                    access.lockActiveGroup(groupId);
                    // The explicit transaction preserves the worker's real MyBatis session cache.
                    Future<ResponseStatusException> pending = executor.submit(() ->
                        assertThrows(ResponseStatusException.class, () ->
                            workerTransaction.executeWithoutResult(ignored ->
                                observedToday.add(3L, kind, work.id()))));
                    assertTrue(assertDoesNotThrow(() -> initialRead.await(10, TimeUnit.SECONDS)),
                        "Worker must finish its preliminary read while the owner holds the group lock");
                    assertFalse(pending.isDone(), "The add must not finish before the owner commits");
                    if ("GROUP_TASK".equals(kind)) {
                        GroupTaskAssigneeUpdateRequest reassignment = new GroupTaskAssigneeUpdateRequest();
                        reassignment.setAssigneeId(4L);
                        tasks.updateGroupTaskAssignee(1L, groupId, work.id(), reassignment);
                    } else {
                        steps.complete(1L, groupId, work.taskId(), work.id(),
                            new GroupTaskStepStatusRequest(true));
                    }
                    return pending;
                });

                assertNotNull(attempt);
                ResponseStatusException rejected = attempt.get(10, TimeUnit.SECONDS);
                int expectedStatus = 403;
                if ("GROUP_STEP".equals(kind)) {
                    expectedStatus = 409;
                }
                assertEquals(expectedStatus, rejected.getStatusCode().value(), kind);
                assertEquals(0L, planCount(), "Rejected stale requests must not insert a manual plan");
            }
        } finally {
            executor.shutdownNow();
            assertTrue(executor.awaitTermination(10, TimeUnit.SECONDS), "Worker must terminate");
        }
    }

    @Test
    void membershipVersionsRolloverAndDeletedOriginsDoNotReviveManualPlans() {
        Work personal = work("PERSONAL", NOW.plusDays(3));
        Work task = work("GROUP_TASK", NOW.plusDays(3));
        Work step = work("GROUP_STEP", null);
        Work automatic = work("GROUP_TASK", NOW);
        for (Work work : List.of(personal, task, step, automatic)) {
            today.add(3L, work.kind(), work.id());
        }
        assertCounts(4, 0, 4);
        long oldVersion = access.requireMember(3L, groupId).getMembershipVersion();
        groups.leaveGroup(3L, groupId);
        assertCounts(1, 0, 1);
        ResponseStatusException left = assertThrows(ResponseStatusException.class,
            () -> today.add(3L, task.kind(), task.id()));
        assertEquals(404, left.getStatusCode().value());
        var request = rejoins.apply(3L, groupId);
        var candidates = rejoins.candidates(1L, groupId, 3L);
        rejoins.approve(1L, groupId, request.getId(), new GroupRecoveryRequest(candidates.snapshot(),
            List.of(task.id(), automatic.id()), List.of(step.id())));
        assertNotEquals(oldVersion, access.requireMember(3L, groupId).getMembershipVersion());
        assertCounts(2, 0, 2);
        assertFalse(item(automatic).isManual());
        today.add(3L, task.kind(), task.id());
        today.add(3L, step.kind(), step.id());
        assertEquals(4L, planCount());
        assertCounts(4, 0, 4);
        // Deleted polymorphic resources may leave plan rows, but must never appear in the query.
        jdbc.update("DELETE FROM tasks WHERE id=?", personal.id());
        jdbc.update("DELETE FROM group_task_steps WHERE id=?", step.id());
        jdbc.update("DELETE FROM group_tasks WHERE id=?", task.id());
        assertCounts(1, 0, 1);
        for (Work work : List.of(personal, task, step)) {
            today.remove(3L, work.kind(), work.id());
        }
        for (String kind : KINDS) {
            Work futureManual = work(kind, NOW.plusDays(3));
            today.add(3L, kind, futureManual.id());
        }
        completed(work("PERSONAL", NOW.minusDays(1)), NOW);
        assertCounts(5, 1, 4);
        clock.set(NOW.toLocalDate().plusDays(1).atStartOfDay());
        assertCounts(1, 0, 1);
        assertEquals(NOW.toLocalDate().plusDays(1), today.list(3L).date());
        assertFalse(item(automatic).isManual());
        assertEquals(4L, planCount());
    }

    @Test
    void weekSupportsDateSpecificPlansWithoutChangingOriginsOrRepeatingOverdueItems() throws Exception {
        LocalDate date = NOW.toLocalDate().plusDays(2);
        Work overdue = work("PERSONAL", NOW.minusDays(1));
        Work dated = work("PERSONAL", date.atTime(12, 0));
        Work step = work("GROUP_STEP", date.atTime(18, 0));
        Work undated = work("GROUP_TASK", null);
        jdbc.update("UPDATE group_tasks SET status='DONE',completed_at=? WHERE id=?", NOW, step.taskId());
        var before = originState();
        for (Work work : List.of(dated, undated)) {
            String path = "/api/planning/days/" + date + "/items/" + work.kind() + "/" + work.id();
            mvc.perform(put(path)).andExpect(status().isNoContent());
            mvc.perform(put(path)).andExpect(status().isNoContent());
        }
        today.add(3L, date.plusDays(1), undated.kind(), undated.id());
        assertEquals(3, planCount());
        assertEquals(before, originState());
        assertEquals(1, day(3L, NOW.toLocalDate()).remaining());
        assertEquals(overdue.id(), day(3L, NOW.toLocalDate()).records().get(0).getId());
        var future = day(3L, date);
        assertEquals(3, future.remaining());
        assertEquals(3, future.records().size());
        assertEquals(1, future.records().stream().filter(item -> item.getId() == dated.id()).count());
        assertTrue(future.records().stream().anyMatch(item -> item.getKind().equals(step.kind()) && item.getId() == step.id()));
        assertTrue(future.records().stream().noneMatch(item -> "OVERDUE".equals(item.getCategory())));
        assertEquals(1, day(3L, date.plusDays(1)).remaining());
        mvc.perform(get("/api/planning/week")).andExpect(status().isOk())
            .andExpect(jsonPath("$.days.length()").value(7))
            .andExpect(jsonPath("$.startDate").value(NOW.toLocalDate().toString()))
            .andExpect(jsonPath("$.endDate").value(NOW.toLocalDate().plusDays(6).toString()));
        today.remove(3L, date, dated.kind(), dated.id());
        assertEquals(3, day(3L, date).remaining(), "Deadline inclusion survives manual removal");
        today.remove(3L, date, undated.kind(), undated.id());
        assertEquals(2, day(3L, date).remaining());
        assertEquals(1, day(3L, date.plusDays(1)).remaining());
        completeThroughService(dated, true);
        assertEquals(1, day(3L, date).remaining(), "Already completed work is not a future pending item");
    }

    @Test
    void planningWritesEnforceDateBoundsOwnershipAndMembership() throws Exception {
        LocalDate date = NOW.toLocalDate().plusDays(6);
        List<Work> all = KINDS.stream().map(kind -> work(kind, null)).toList();
        for (String invalid : List.of(NOW.toLocalDate().minusDays(1).toString(),
                NOW.toLocalDate().plusDays(7).toString(), "not-a-date", "2026-02-30")) {
            mvc.perform(put("/api/planning/days/" + invalid + "/items/PERSONAL/1"))
                .andExpect(status().isBadRequest());
            mvc.perform(delete("/api/planning/days/" + invalid + "/items/PERSONAL/1"))
                .andExpect(status().isBadRequest());
        }
        for (Work work : all) {
            today.add(3L, date, work.kind(), work.id());
            completed(work, NOW);
            assertEquals(409, assertThrows(ResponseStatusException.class,
                () -> today.add(3L, date, work.kind(), work.id())).getStatusCode().value());
            completeThroughService(work, false);
        }
        assertEquals(3, day(3L, date).remaining());
        assertEquals(0, day(4L, date).remaining());
        assertEquals(404, assertThrows(ResponseStatusException.class,
            () -> today.add(4L, date, "PERSONAL", all.get(0).id())).getStatusCode().value());
        assertEquals(403, assertThrows(ResponseStatusException.class,
            () -> today.add(4L, date, "GROUP_TASK", all.get(1).id())).getStatusCode().value());
        today.remove(4L, date, "PERSONAL", all.get(0).id());
        assertEquals(3, planCount());
        groups.leaveGroup(3L, groupId);
        assertEquals(1, day(3L, date).remaining());
        assertEquals(404, assertThrows(ResponseStatusException.class,
            () -> today.add(3L, date, "GROUP_STEP", all.get(2).id())).getStatusCode().value());
    }

    @Test
    void weekPreviewIsReadOnlyDeduplicatesGeneratedAndDeletedPeriodsAndKeepsCountsSeparate() {
        var created = recurrences.create(3L, dailyRule());
        Long ruleId = created.rule().getId();
        long tasksBefore = jdbc.queryForObject("SELECT COUNT(*) FROM tasks", Long.class);
        long occurrencesBefore = jdbc.queryForObject("SELECT COUNT(*) FROM task_recurrence_occurrences", Long.class);
        for (int i = 0; i < 2; i++) {
            var response = planning.list(3L);
            assertEquals(7, response.days().size());
            assertEquals(1, response.days().get(0).remaining());
            assertEquals(0, response.days().get(0).previewCount());
            for (var day : response.days().subList(1, 7)) {
                assertEquals(0, day.total());
                assertEquals(0, day.remaining());
                assertEquals(1, day.previewCount());
                var item = day.records().get(0);
                assertTrue(item.isPreview());
                assertNull(item.getId());
                assertNull(item.getTaskId());
                assertNull(item.getDueAt());
                assertEquals(ruleId, item.getRecurrenceRuleId());
                assertEquals(day.date(), item.getOccurrenceDate());
            }
        }
        assertEquals(tasksBefore, jdbc.queryForObject("SELECT COUNT(*) FROM tasks", Long.class));
        assertEquals(occurrencesBefore, jdbc.queryForObject("SELECT COUNT(*) FROM task_recurrence_occurrences", Long.class));
        assertEquals(0, planCount());
        assertTrue(planning.list(4L).days().stream().allMatch(day -> day.previewCount() == 0));
        jdbc.update("DELETE FROM task_steps WHERE task_id=?", created.task().getId());
        jdbc.update("DELETE FROM tasks WHERE id=?", created.task().getId());
        assertEquals(0, day(3L, NOW.toLocalDate()).previewCount(), "Deleted period must not reappear");
        clock.set(NOW.plusDays(1));
        var generated = recurrences.generateDueOccurrence(ruleId);
        assertNotNull(generated);
        assertEquals(1, planning.list(3L).days().get(0).remaining());
        assertEquals(0, planning.list(3L).days().get(0).previewCount());
        recurrences.updateStatus(3L, ruleId, "PAUSED");
        assertTrue(planning.list(3L).days().stream().allMatch(day -> day.previewCount() == 0));
        assertEquals(1, planning.list(3L).days().get(0).remaining());
    }

    @Test
    void futureTeamPlansDoNotReviveOnRejoinAndDisappearOnArchive() {
        LocalDate date = NOW.toLocalDate().plusDays(3);
        Work task = work("GROUP_TASK", null);
        Work step = work("GROUP_STEP", null);
        today.add(3L, date, task.kind(), task.id());
        today.add(3L, date, step.kind(), step.id());
        assertEquals(2, day(3L, date).remaining());
        groups.leaveGroup(3L, groupId);
        assertEquals(0, day(3L, date).remaining());
        assertEquals(3L, groupTaskMapper.selectById(task.id()).getAssigneeId());
        assertEquals(3L, groupStepMapper.selectById(step.id()).getAssigneeId());
        var request = rejoins.apply(3L, groupId);
        var candidates = rejoins.candidates(1L, groupId, 3L);
        rejoins.approve(1L, groupId, request.getId(), new GroupRecoveryRequest(candidates.snapshot(),
            List.of(task.id()), List.of(step.id())));
        assertEquals(0, day(3L, date).remaining(), "An earlier membership's personal plans must not revive");
        today.add(3L, date, task.kind(), task.id());
        today.add(3L, date, step.kind(), step.id());
        assertEquals(2, day(3L, date).remaining());
        lifecycle.archive(1L, groupId);
        assertEquals(0, day(3L, date).remaining());
        assertEquals(409, assertThrows(ResponseStatusException.class,
            () -> today.add(3L, date, step.kind(), step.id())).getStatusCode().value());
        assertEquals(3L, groupTaskMapper.selectById(task.id()).getAssigneeId());
        assertEquals(3L, groupStepMapper.selectById(step.id()).getAssigneeId());
    }

    @Test
    void previewRespectsWeekdaysDateBoundsTemplateEditsAndMonthEndClamping() {
        TaskRecurrenceRequest request = dailyRule();
        request.setFrequency("CUSTOM_WEEKDAYS");
        request.setWeekdays(List.of(5, 7));
        request.setStartDate(NOW.toLocalDate().plusDays(2));
        request.setEndDate(NOW.toLocalDate().plusDays(4));
        request.setDueTime(LocalTime.of(18, 30));
        var created = recurrences.create(3L, request);
        assertNull(created.task());
        var previews = recurrences.preview(3L, NOW.toLocalDate(), NOW.toLocalDate().plusDays(6));
        assertEquals(List.of(LocalDate.of(2026, 11, 6), LocalDate.of(2026, 11, 8)),
            previews.stream().map(item -> item.occurrenceDate()).toList());
        assertEquals(LocalDateTime.of(2026, 11, 6, 18, 30), previews.get(0).dueAt());
        request.setTitle("edited future title");
        recurrences.update(3L, created.rule().getId(), request);
        assertTrue(recurrences.preview(3L, NOW.toLocalDate(), NOW.toLocalDate().plusDays(6)).stream()
            .allMatch(item -> "edited future title".equals(item.title())));
        recurrences.updateStatus(3L, created.rule().getId(), "STOPPED");
        assertTrue(recurrences.preview(3L, NOW.toLocalDate(), NOW.toLocalDate().plusDays(6)).isEmpty());
        clock.set(LocalDateTime.of(2028, 2, 26, 10, 0));
        TaskRecurrenceRequest monthly = dailyRule();
        monthly.setFrequency("MONTHLY");
        monthly.setMonthDay(31);
        monthly.setStartDate(LocalDate.of(2028, 2, 1));
        recurrences.create(3L, monthly);
        var monthPreviews = recurrences.preview(3L, LocalDate.of(2028, 2, 26), LocalDate.of(2028, 3, 3));
        assertEquals(1, monthPreviews.size());
        assertEquals(LocalDate.of(2028, 2, 29), monthPreviews.get(0).occurrenceDate());
    }

    private SevenDayResponse.Day day(Long userId, LocalDate date) {
        return planning.list(userId).days().stream().filter(day -> day.date().equals(date)).findFirst().orElseThrow();
    }

    private Work work(String kind, LocalDateTime dueAt) {
        return insert(kind, ++sequence, dueAt);
    }

    private Work insert(String kind, long id, LocalDateTime dueAt) {
        if ("PERSONAL".equals(kind)) {
            jdbc.update("INSERT INTO tasks(id,user_id,title,due_at,created_at,updated_at) VALUES(?,3,?,?,?,?)",
                id, "personal " + id, dueAt, NOW, NOW);
            return new Work(kind, id, id);
        }
        if ("GROUP_TASK".equals(kind)) {
            jdbc.update("INSERT INTO group_tasks(id,group_id,creator_id,assignee_id,title,due_at) VALUES(?,?,1,3,?,?)",
                id, groupId, "task " + id, dueAt);
            return new Work(kind, id, id);
        }
        long parent = ++sequence;
        jdbc.update("INSERT INTO group_tasks(id,group_id,creator_id,title,due_at) VALUES(?,?,1,?,?)",
            parent, groupId, "parent " + parent, dueAt);
        jdbc.update("INSERT INTO group_task_steps(id,group_task_id,creator_id,assignee_id,title,step_order) "
            + "VALUES(?,?,1,3,?,0)", id, parent, "step " + id);
        return new Work(kind, id, parent);
    }

    private TaskRecurrenceRequest dailyRule() {
        TaskRecurrenceRequest request = new TaskRecurrenceRequest();
        request.setTitle("daily reading");
        request.setFrequency("DAILY");
        request.setStartDate(NOW.toLocalDate());
        request.setStepTitles(List.of("read"));
        return request;
    }

    private void completed(Work work, LocalDateTime at) {
        if ("GROUP_STEP".equals(work.kind())) {
            jdbc.update("UPDATE group_task_steps SET completed=1,completed_at=? WHERE id=?", at, work.id());
        } else {
            jdbc.update("UPDATE " + table(work) + " SET status='DONE',completed_at=? WHERE id=?", at, work.id());
        }
    }

    private void completeThroughService(Work work, boolean done) {
        String status = "TODO";
        if (done) {
            status = "DONE";
        }
        switch (work.kind()) {
            case "PERSONAL" -> {
                TaskStatusUpdateRequest request = new TaskStatusUpdateRequest();
                request.setStatus(status);
                personalTasks.updateTaskStatus(3L, work.id(), request);
            }
            case "GROUP_TASK" -> {
                GroupTaskStatusUpdateRequest request = new GroupTaskStatusUpdateRequest();
                request.setStatus(status);
                tasks.updateGroupTaskStatus(3L, groupId, work.id(), request);
            }
            case "GROUP_STEP" -> steps.complete(3L, groupId, work.taskId(), work.id(),
                new GroupTaskStepStatusRequest(done));
            default -> throw new IllegalArgumentException(work.kind());
        }
    }

    private LocalDateTime completedAt(Work work) {
        return jdbc.queryForObject("SELECT completed_at FROM " + table(work) + " WHERE id=?",
            LocalDateTime.class, work.id());
    }

    private String table(Work work) {
        return switch (work.kind()) {
            case "PERSONAL" -> "tasks";
            case "GROUP_TASK" -> "group_tasks";
            case "GROUP_STEP" -> "group_task_steps";
            default -> throw new IllegalArgumentException(work.kind());
        };
    }

    private void assertCounts(long total, long completed, long remaining) {
        TodayResponse response = today.list(3L);
        assertEquals(total, response.total(), "total");
        assertEquals(completed, response.completed(), "completed");
        assertEquals(remaining, response.remaining(), "remaining");
        assertEquals(remaining, response.records().size(), "unfinished records");
        assertEquals(total, completed + remaining);
        assertTrue(response.records().stream().noneMatch(item -> "DONE".equals(item.getStatus())));
    }

    private TodayItemResponse item(Work work) {
        return today.list(3L).records().stream()
            .filter(item -> work.kind().equals(item.getKind()) && item.getId() == work.id())
            .findFirst().orElseThrow();
    }

    private long planCount() {
        return jdbc.queryForObject("SELECT COUNT(*) FROM today_plan_items", Long.class);
    }

    private Map<String, List<Map<String, Object>>> originState() {
        Map<String, List<Map<String, Object>>> state = new LinkedHashMap<>();
        for (String table : List.of("tasks", "group_tasks", "group_task_steps")) {
            state.put(table, jdbc.queryForList("SELECT * FROM " + table + " ORDER BY id"));
        }
        return state;
    }

    private String path(Work work) {
        return "/api/today/items/" + work.kind() + "/" + work.id();
    }

    private void identity(Long userId) {
        SecurityContextHolder.getContext().setAuthentication(
            new UsernamePasswordAuthenticationToken(userId, null, List.of()));
    }
}
