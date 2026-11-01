package com.qijx.aitodo.group;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import java.time.LocalDateTime;
import java.util.*;
import java.util.concurrent.*;
import javax.sql.DataSource;
import org.junit.jupiter.api.*;
import org.mybatis.spring.annotation.MapperScan;
import com.baomidou.mybatisplus.extension.spring.MybatisSqlSessionFactoryBean;
import org.apache.ibatis.session.SqlSessionFactory;
import org.h2.jdbcx.JdbcDataSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.*;
import org.springframework.core.io.FileSystemResource;
import org.springframework.http.HttpStatus;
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
import org.springframework.transaction.annotation.EnableTransactionManagement;
import org.springframework.web.server.ResponseStatusException;
import com.qijx.aitodo.common.config.MybatisPlusConfig;
import com.qijx.aitodo.group.controller.*;
import com.qijx.aitodo.group.dto.*;
import com.qijx.aitodo.group.entity.*;
import com.qijx.aitodo.group.mapper.*;
import com.qijx.aitodo.group.service.*;

@SpringJUnitConfig(GroupLifecycleIntegrationTest.Config.class)
class GroupLifecycleIntegrationTest {
    @Configuration
    @EnableTransactionManagement
    @ComponentScan("com.qijx.aitodo.group")
    @MapperScan({"com.qijx.aitodo.group.mapper", "com.qijx.aitodo.user.mapper", "com.qijx.aitodo.task.mapper"})
    @Import(MybatisPlusConfig.class)
    static class Config {
        @Bean
        com.qijx.aitodo.task.service.TaskService personalTasks(com.qijx.aitodo.task.mapper.TaskMapper tasks,
                com.qijx.aitodo.task.mapper.TaskStepMapper steps) {
            var redis = new org.springframework.data.redis.core.StringRedisTemplate() {
                @Override
                public Boolean delete(String key) {
                    return true;
                }
            };
            return new com.qijx.aitodo.task.service.TaskService(tasks, redis, steps);
        }
        @Bean
        DataSource dataSource() {
            JdbcDataSource source = new JdbcDataSource();
            source.setURL("jdbc:h2:mem:group_lifecycle;MODE=MySQL;DB_CLOSE_DELAY=-1;DATABASE_TO_LOWER=TRUE");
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
    }

    @Autowired GroupService groups;
    @Autowired GroupTaskService tasks;
    @Autowired GroupCollaborationService collaborations;
    @Autowired com.qijx.aitodo.task.service.TaskService personalTasks;
    @Autowired com.qijx.aitodo.task.mapper.TaskMapper personalTaskMapper;
    @Autowired com.qijx.aitodo.task.mapper.TaskStepMapper personalStepMapper;
    @Autowired GroupTaskStepService steps;
    @Autowired GroupRejoinService rejoins;
    @Autowired GroupInvitationService invitations;
    @Autowired GroupLifecycleService lifecycle;
    @Autowired GroupNotificationService notifications;
    @Autowired GroupAccessService access;
    @Autowired GroupTaskMapper taskMapper;
    @Autowired GroupTaskStepMapper stepMapper;
    @Autowired TaskGroupMapper groupMapper;
    @Autowired TaskGroupMemberMapper memberMapper;
    @Autowired GroupRejoinRequestMapper requestMapper;
    @Autowired GroupTaskController taskController;
    @Autowired GroupCollaborationController collaborationController;
    @Autowired GroupTaskStepController stepController;
    @Autowired GroupLifecycleController lifecycleController;
    @Autowired GroupController groupController;
    @Autowired GroupInvitationController invitationController;
    @Autowired JdbcTemplate jdbc;
    Long groupId;

    @BeforeEach
    void setup() {
        for (String table : List.of("group_notifications", "group_ownership_transfers", "group_rejoin_requests",
                "task_group_invitations", "group_task_steps", "group_tasks", "task_group_members", "task_groups", "task_steps", "tasks", "users")) {
            jdbc.update("DELETE FROM " + table);
        }
        for (long id = 1; id <= 5; id++) {
            jdbc.update("INSERT INTO users(id,username,email,password_hash,created_at,updated_at) VALUES(?,?,?,?,CURRENT_TIMESTAMP,CURRENT_TIMESTAMP)",
                id, "user" + id, "user" + id + "@test.local", "hash");
        }
        GroupCreateRequest request = new GroupCreateRequest();
        request.setName("team");
        groupId = groups.createGroup(1L, request).getId();
        addMember(2L, "ADMIN");
        addMember(3L, "MEMBER");
        addMember(4L, "MEMBER");
    }

    @AfterEach
    void clearIdentity() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void leavingPreservesAssignmentsAndRevokesAllGroupAccess() {
        GroupTaskResponse task = task(3L, "unfinished");
        task(3L, "second unfinished");
        GroupTaskStepResponse step = step(task.getId(), 3L, "step");
        GroupWorkloadResponse preview = groups.previewDeparture(3L, groupId, 3L);
        assertEquals(2, preview.tasks().size());
        assertEquals(1, preview.steps().size());
        groups.leaveGroup(3L, groupId);
        assertEquals(3L, taskMapper.selectById(task.getId()).getAssigneeId());
        assertEquals(3L, stepMapper.selectById(step.getId()).getAssigneeId());
        assertTrue(tasks.getGroupTaskDetail(1L, groupId, task.getId()).isAssigneeLeft());
        assertTrue(tasks.listGroupTasks(1L, groupId, 1L, 10L).getRecords().get(0).isAssigneeLeft());
        assertTrue(steps.list(1L, groupId, task.getId()).get(0).isAssigneeLeft());
        assertEquals("LEFT", access.findMembership(3L, groupId).getStatus());
        assertTrue(groups.listMyGroups(3L).isEmpty());
        assertEquals(1, groups.listFormerGroups(3L).size());
        assertEquals("LEFT", groups.listFormerGroups(3L).get(0).membershipStatus());
        assertEquals("user3", rejoins.listFormerMembers(1L, groupId).get(0).username());
        error(404, () -> groups.getGroupDetail(3L, groupId));
        error(404, () -> tasks.getGroupTaskDetail(3L, groupId, task.getId()));
        error(404, () -> steps.list(3L, groupId, task.getId()));
        assertTrue(notifications.list(1L, 0).get(0).getPayload().contains("unfinished"));
        assertTrue(notifications.list(2L, 0).get(0).getPayload().contains("step"));
    }

    @Test
    void adminCanLeaveWithUnfinishedWorkAndOwnerCannotLeave() {
        task(2L, "admin work");
        assertEquals(1, groups.previewDeparture(2L, groupId, 2L).tasks().size());
        groups.leaveGroup(2L, groupId);
        assertEquals("LEFT", access.findMembership(2L, groupId).getStatus());
        error(409, () -> groups.leaveGroup(1L, groupId));
        assertEquals("OWNER", access.requireMember(1L, groupId).getRole());
    }

    @Test
    void memberCanLeaveWithoutUnfinishedWorkAndManagersAreNotified() {
        assertTrue(groups.previewDeparture(3L, groupId, 3L).tasks().isEmpty());
        assertTrue(groups.previewDeparture(3L, groupId, 3L).steps().isEmpty());
        groups.leaveGroup(3L, groupId);
        assertEquals("MEMBER_DEPARTED", notifications.list(1L, 0).get(0).getType());
        assertEquals("MEMBER_DEPARTED", notifications.list(2L, 0).get(0).getType());
        error(404, () -> groups.leaveGroup(3L, groupId));
    }

    @Test
    void selfRemovalUsesExplicitLeaveEndpoint() {
        error(400, () -> groups.removeMember(2L, groupId, 2L));
    }

    @Test
    void ownerAndAdminRemovalPermissions() {
        error(409, () -> groups.removeMember(2L, groupId, 1L));
        error(403, () -> groups.removeMember(3L, groupId, 4L));
        addMember(5L, "ADMIN");
        error(403, () -> groups.removeMember(2L, groupId, 5L));
        groups.removeMember(1L, groupId, 5L);
        assertEquals("REMOVED", access.findMembership(5L, groupId).getStatus());
        groups.removeMember(2L, groupId, 3L);
        assertEquals("MEMBER_REMOVED", notifications.list(3L, 0).get(0).getType());
    }

    @Test
    void recoverySelectsTasksAndStepsButDoesNotTouchCompletedOrReassignedWork() {
        GroupTaskResponse kept = task(3L, "keep");
        GroupTaskResponse cleared = task(3L, "clear");
        GroupTaskResponse reassigned = task(3L, "reassigned");
        GroupTaskResponse completed = task(3L, "done");
        tasks.updateGroupTaskStatus(1L, groupId, completed.getId(), statusRequest("DONE"));
        GroupTaskStepResponse keepStep = step(kept.getId(), 3L, "keep step");
        GroupTaskStepResponse clearStep = step(kept.getId(), 3L, "clear step");
        GroupTaskStepResponse doneStep = step(kept.getId(), 3L, "done step");
        steps.complete(3L, groupId, kept.getId(), doneStep.getId(), new GroupTaskStepStatusRequest(true));
        groups.leaveGroup(3L, groupId);
        tasks.updateGroupTaskAssignee(1L, groupId, reassigned.getId(), assignee(4L));
        GroupRejoinRequest request = rejoins.apply(3L, groupId);
        GroupWorkloadResponse candidates = rejoins.candidates(2L, groupId, 3L);
        assertEquals(2, candidates.tasks().size());
        assertEquals(2, candidates.steps().size());
        rejoins.approve(2L, groupId, request.getId(), new GroupRecoveryRequest(candidates.snapshot(),
            List.of(kept.getId()), List.of(keepStep.getId())));
        assertEquals("ACTIVE", access.requireMember(3L, groupId).getStatus());
        assertEquals("MEMBER", access.requireMember(3L, groupId).getRole());
        assertNull(taskMapper.selectById(cleared.getId()).getAssigneeId());
        assertNull(stepMapper.selectById(clearStep.getId()).getAssigneeId());
        assertEquals(3L, taskMapper.selectById(kept.getId()).getAssigneeId());
        assertEquals(3L, taskMapper.selectById(completed.getId()).getAssigneeId());
        assertEquals(3L, stepMapper.selectById(doneStep.getId()).getAssigneeId());
        assertEquals(4L, taskMapper.selectById(reassigned.getId()).getAssigneeId());
        assertFalse(tasks.getGroupTaskDetail(3L, groupId, kept.getId()).isAssigneeLeft());
        error(409, () -> rejoins.approve(2L, groupId, request.getId(),
            new GroupRecoveryRequest(candidates.snapshot(), List.of(), List.of())));
    }

    @Test
    void staleRecoveryDoesNotOverwriteAReassignmentOrActivateMembership() {
        GroupTaskResponse task = task(3L, "before");
        groups.leaveGroup(3L, groupId);
        GroupRejoinRequest request = rejoins.apply(3L, groupId);
        GroupWorkloadResponse candidates = rejoins.candidates(1L, groupId, 3L);
        tasks.updateGroupTaskAssignee(1L, groupId, task.getId(), assignee(4L));
        error(409, () -> rejoins.approve(1L, groupId, request.getId(),
            new GroupRecoveryRequest(candidates.snapshot(), List.of(task.getId()), List.of())));
        assertEquals("LEFT", access.findMembership(3L, groupId).getStatus());
        assertEquals("PENDING", requestMapper.selectById(request.getId()).getStatus());
        assertEquals(4L, taskMapper.selectById(task.getId()).getAssigneeId());
    }

    @Test
    void recoveryRollsBackAssignmentsAndMembershipWhenNotificationFails() {
        GroupTaskResponse task = task(3L, "must remain assigned");
        GroupTaskStepResponse step = step(task.getId(), 3L, "must remain assigned step");
        groups.leaveGroup(3L, groupId);
        GroupRejoinRequest request = rejoins.apply(3L, groupId);
        var candidates = rejoins.candidates(1L, groupId, 3L);
        jdbc.execute("ALTER TABLE group_notifications ADD CONSTRAINT reject_rejoin_notification CHECK(type <> 'REJOIN_APPROVED')");
        try {
            assertThrows(org.springframework.dao.DataIntegrityViolationException.class, () ->
                rejoins.approve(1L, groupId, request.getId(),
                    new GroupRecoveryRequest(candidates.snapshot(), List.of(), List.of())));
        } finally {
            jdbc.execute("ALTER TABLE group_notifications DROP CONSTRAINT reject_rejoin_notification");
        }
        assertEquals("LEFT", access.findMembership(3L, groupId).getStatus());
        assertEquals("PENDING", requestMapper.selectById(request.getId()).getStatus());
        assertEquals(3L, taskMapper.selectById(task.getId()).getAssigneeId());
        assertEquals(3L, stepMapper.selectById(step.getId()).getAssigneeId());
    }

    @Test
    void invalidSelectionAndUnknownApplicantCannotJoin() {
        GroupTaskResponse task = task(3L, "one");
        groups.leaveGroup(3L, groupId);
        error(404, () -> rejoins.apply(5L, groupId));
        GroupRejoinRequest request = rejoins.apply(3L, groupId);
        GroupWorkloadResponse candidates = rejoins.candidates(1L, groupId, 3L);
        error(400, () -> rejoins.approve(1L, groupId, request.getId(), new GroupRecoveryRequest(
            candidates.snapshot(), List.of(task.getId(), task.getId()), List.of())));
        error(400, () -> rejoins.approve(1L, groupId, request.getId(), new GroupRecoveryRequest(
            candidates.snapshot(), List.of(999L), List.of())));
        rejoins.reject(1L, groupId, request.getId());
        assertEquals("LEFT", access.findMembership(3L, groupId).getStatus());
        assertEquals("REJOIN_REJECTED", notifications.list(3L, 0).get(0).getType());
    }

    @Test
    void invitationForFormerMemberRequiresManagerRecoveryChoices() {
        GroupTaskResponse task = task(3L, "restore");
        groups.leaveGroup(3L, groupId);
        InvitationCreateRequest invitation = invite("user3");
        error(409, () -> invitations.createInvitation(1L, groupId, invitation));
        GroupWorkloadResponse candidates = rejoins.candidates(1L, groupId, 3L);
        invitation.setRecoverySnapshot(candidates.snapshot());
        invitation.setRestoreTaskIds(List.of());
        Long invitationId = invitations.createInvitation(1L, groupId, invitation).getId();
        invitations.acceptInvitation(3L, invitationId);
        assertNull(taskMapper.selectById(task.getId()).getAssigneeId());
        assertEquals("ACTIVE", access.requireMember(3L, groupId).getStatus());
        error(409, () -> invitations.acceptInvitation(3L, invitationId));
    }

    @Test
    void staleInvitationCannotBypassRecoveryReview() {
        GroupTaskResponse task = task(3L, "restore");
        groups.leaveGroup(3L, groupId);
        GroupWorkloadResponse candidates = rejoins.candidates(1L, groupId, 3L);
        InvitationCreateRequest invitation = invite("user3");
        invitation.setRecoverySnapshot(candidates.snapshot());
        invitation.setRestoreTaskIds(List.of(task.getId()));
        Long invitationId = invitations.createInvitation(1L, groupId, invitation).getId();
        tasks.updateGroupTaskAssignee(1L, groupId, task.getId(), assignee(4L));
        error(409, () -> invitations.acceptInvitation(3L, invitationId));
        invitations.cancelInvitation(1L, groupId, invitationId);
        assertEquals("LEFT", access.findMembership(3L, groupId).getStatus());
    }

    @Test
    void newMemberInvitationKeepsExistingApiBehavior() {
        Long invitationId = invitations.createInvitation(2L, groupId, invite("user5@test.local")).getId();
        assertEquals(1, invitations.listPendingInvitations(5L).size());
        GroupResponse response = invitations.acceptInvitation(5L, invitationId);
        assertEquals("MEMBER", response.getCurrentUserRole());
        assertEquals("ACTIVE", response.getStatus());
        error(409, () -> invitations.acceptInvitation(5L, invitationId));
    }

    @Test
    void transferRequiresConsentAndLeavesFormerOwnerAsMember() {
        Long rejected = lifecycle.proposeTransfer(1L, groupId, 3L).getId();
        lifecycle.rejectTransfer(3L, rejected);
        assertEquals(1L, groupMapper.selectById(groupId).getOwnerId());
        Long accepted = lifecycle.proposeTransfer(1L, groupId, 3L).getId();
        lifecycle.acceptTransfer(3L, accepted);
        assertEquals(3L, groupMapper.selectById(groupId).getOwnerId());
        assertEquals(1L, groupMapper.selectById(groupId).getCreatorId());
        assertEquals("MEMBER", access.requireMember(1L, groupId).getRole());
        assertEquals("OWNER", access.requireMember(3L, groupId).getRole());
        error(409, () -> lifecycle.acceptTransfer(3L, accepted));
        groups.leaveGroup(1L, groupId);
        assertEquals("LEFT", access.findMembership(1L, groupId).getStatus());
    }

    @Test
    void transferToDepartedRecipientIsCancelledAndCannotReviveAfterRejoin() {
        Long transfer = lifecycle.proposeTransfer(1L, groupId, 3L).getId();
        groups.leaveGroup(3L, groupId);
        GroupRejoinRequest request = rejoins.apply(3L, groupId);
        var candidates = rejoins.candidates(1L, groupId, 3L);
        rejoins.approve(1L, groupId, request.getId(), new GroupRecoveryRequest(candidates.snapshot(), List.of(), List.of()));
        error(409, () -> lifecycle.acceptTransfer(3L, transfer));
        assertEquals(1L, groupMapper.selectById(groupId).getOwnerId());
    }

    @Test
    void transferCannotViolateExistingGroupNameUniqueness() {
        GroupCreateRequest duplicateName = new GroupCreateRequest();
        duplicateName.setName("team");
        groups.createGroup(3L, duplicateName);
        Long transfer = lifecycle.proposeTransfer(1L, groupId, 3L).getId();
        error(409, () -> lifecycle.acceptTransfer(3L, transfer));
        assertEquals(1L, groupMapper.selectById(groupId).getOwnerId());
        assertEquals("OWNER", access.requireMember(1L, groupId).getRole());
        assertEquals("MEMBER", access.requireMember(3L, groupId).getRole());
    }

    @Test
    void archiveFreezesMembershipAndRejectsEveryWritePath() {
        GroupTaskResponse task = task(3L, "history");
        GroupTaskStepResponse step = step(task.getId(), 3L, "history step");
        groups.leaveGroup(4L, groupId);
        groups.removeMember(1L, groupId, 2L);
        Long invitation = invitations.createInvitation(1L, groupId, invite("user5")).getId();
        lifecycle.archive(1L, groupId);
        assertTrue(groups.listMyGroups(1L).isEmpty());
        assertEquals(1, groups.listArchivedGroups(3L).size());
        assertTrue(groups.listArchivedGroups(4L).isEmpty());
        assertTrue(groups.listArchivedGroups(2L).isEmpty());
        assertNotNull(groups.getGroupDetail(3L, groupId).getArchivedAt());
        assertEquals("history", tasks.getGroupTaskDetail(3L, groupId, task.getId()).getTitle());
        assertEquals(1, steps.list(3L, groupId, task.getId()).size());
        error(404, () -> groups.getGroupDetail(4L, groupId));
        error(404, () -> tasks.getGroupTaskDetail(4L, groupId, task.getId()));
        error(409, () -> tasks.createGroupTask(1L, groupId, taskRequest(3L, "blocked")));
        error(409, () -> tasks.updateGroupTask(1L, groupId, task.getId(), new GroupTaskUpdateRequest()));
        error(409, () -> tasks.deleteGroupTask(1L, groupId, task.getId()));
        error(409, () -> tasks.updateGroupTaskStatus(3L, groupId, task.getId(), statusRequest("DONE")));
        error(409, () -> tasks.updateGroupTaskAssignee(1L, groupId, task.getId(), assignee(2L)));
        error(409, () -> steps.create(1L, groupId, task.getId(), stepRequest(2L, "blocked")));
        error(409, () -> steps.update(1L, groupId, task.getId(), step.getId(), new GroupTaskStepUpdateRequest("x", 1)));
        error(409, () -> steps.assign(1L, groupId, task.getId(), step.getId(), assignee(2L)));
        error(409, () -> steps.complete(3L, groupId, task.getId(), step.getId(), new GroupTaskStepStatusRequest(true)));
        error(409, () -> steps.delete(1L, groupId, task.getId(), step.getId()));
        error(409, () -> groups.leaveGroup(3L, groupId));
        error(409, () -> groups.removeMember(1L, groupId, 3L));
        GroupMemberRoleUpdateRequest role = new GroupMemberRoleUpdateRequest();
        role.setRole("ADMIN");
        error(409, () -> groups.updateMemberRole(1L, groupId, 3L, role));
        error(409, () -> invitations.acceptInvitation(5L, invitation));
        error(409, () -> invitations.createInvitation(1L, groupId, invite("user5")));
        error(409, () -> lifecycle.proposeTransfer(1L, groupId, 3L));
        error(409, () -> lifecycle.archive(1L, groupId));
        error(409, () -> rejoins.apply(4L, groupId));
    }

    @Test
    void stepAssigneeCanExecuteButCannotManageOtherSteps() {
        GroupTaskResponse task = task(3L, "task");
        GroupTaskStepResponse step = step(task.getId(), 4L, "step");
        assertTrue(steps.complete(4L, groupId, task.getId(), step.getId(), new GroupTaskStepStatusRequest(true)).getCompleted());
        error(403, () -> steps.update(4L, groupId, task.getId(), step.getId(), new GroupTaskStepUpdateRequest("x", 1)));
        error(403, () -> steps.assign(4L, groupId, task.getId(), step.getId(), assignee(2L)));
        error(403, () -> steps.delete(4L, groupId, task.getId(), step.getId()));
        steps.assign(3L, groupId, task.getId(), step.getId(), assignee(null));
        assertNull(stepMapper.selectById(step.getId()).getAssigneeId());
        steps.update(3L, groupId, task.getId(), step.getId(), new GroupTaskStepUpdateRequest("updated", 2));
        assertEquals("updated", steps.list(1L, groupId, task.getId()).get(0).getTitle());
        steps.delete(3L, groupId, task.getId(), step.getId());
        assertNull(stepMapper.selectById(step.getId()));
    }

    @Test
    void reassignmentRejectsDepartedAndNonGroupUsersForTasksAndSteps() {
        GroupTaskResponse task = task(3L, "task");
        GroupTaskStepResponse step = step(task.getId(), 4L, "step");
        groups.leaveGroup(3L, groupId);
        error(400, () -> tasks.updateGroupTaskAssignee(1L, groupId, task.getId(), assignee(3L)));
        error(400, () -> steps.assign(1L, groupId, task.getId(), step.getId(), assignee(3L)));
        error(400, () -> steps.assign(1L, groupId, task.getId(), step.getId(), assignee(5L)));
        error(404, () -> steps.complete(3L, groupId, task.getId(), step.getId(), new GroupTaskStepStatusRequest(true)));
        tasks.updateGroupTaskAssignee(1L, groupId, task.getId(), assignee(2L));
        assertEquals(4L, stepMapper.selectById(step.getId()).getAssigneeId());
    }

    @Test
    void taskCrudAndCrossGroupStepIdsStayIsolated() {
        GroupTaskResponse task = task(3L, "task");
        GroupTaskStepResponse step = step(task.getId(), 3L, "step");
        GroupTaskResponse otherTask = task(4L, "other task");
        error(404, () -> steps.update(1L, groupId, otherTask.getId(), step.getId(), new GroupTaskStepUpdateRequest("x", 0)));
        error(403, () -> tasks.deleteGroupTask(3L, groupId, task.getId()));
        tasks.updateGroupTaskStatus(3L, groupId, task.getId(), statusRequest("DONE"));
        error(403, () -> tasks.updateGroupTaskStatus(4L, groupId, task.getId(), statusRequest("TODO")));
        GroupTaskUpdateRequest update = new GroupTaskUpdateRequest();
        update.setTitle("renamed");
        update.setPriority("HIGH");
        assertEquals("renamed", tasks.updateGroupTask(2L, groupId, task.getId(), update).getTitle());
        tasks.deleteGroupTask(2L, groupId, task.getId());
        assertNull(taskMapper.selectById(task.getId()));
        assertNull(stepMapper.selectById(step.getId()));
    }

    @Test
    void notificationSnapshotCannotLeakInternalWorkAfterManagerLeaves() {
        task(3L, "private task");
        groups.leaveGroup(3L, groupId);
        assertTrue(notifications.list(2L, 0).get(0).getPayload().contains("private task"));
        Long notificationId = notifications.list(2L, 0).get(0).getId();
        error(404, () -> notifications.markRead(4L, notificationId));
        notifications.markRead(2L, notificationId);
        assertNotNull(notifications.list(2L, 0).get(0).getReadAt());
        groups.leaveGroup(2L, groupId);
        assertEquals("{}", notifications.list(2L, 0).get(0).getPayload());
    }

    @Test
    void concurrentApprovalsDoNotCreateTwoMembershipsOrOwners() throws Exception {
        Long transfer = lifecycle.proposeTransfer(1L, groupId, 3L).getId();
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            Callable<Boolean> accept = () -> {
                try {
                    lifecycle.acceptTransfer(3L, transfer);
                    return true;
                } catch (ResponseStatusException exception) {
                    assertEquals(HttpStatus.CONFLICT, exception.getStatusCode());
                    return false;
                }
            };
            var results = pool.invokeAll(List.of(accept, accept));
            int success = 0;
            for (var result : results) {
                if (result.get()) success++;
            }
            assertEquals(1, success);
            assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM task_group_members WHERE group_id=? AND status='ACTIVE' AND role='OWNER'", Integer.class, groupId));
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void concurrentRejoinApprovalCommitsOnlyOnce() throws Exception {
        GroupTaskResponse task = task(3L, "recover once");
        groups.leaveGroup(3L, groupId);
        Long requestId = rejoins.apply(3L, groupId).getId();
        var candidates = rejoins.candidates(1L, groupId, 3L);
        GroupRecoveryRequest selection = new GroupRecoveryRequest(candidates.snapshot(), List.of(task.getId()), List.of());
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            Callable<Boolean> approve = () -> {
                try {
                    rejoins.approve(1L, groupId, requestId, selection);
                    return true;
                } catch (ResponseStatusException exception) {
                    assertEquals(HttpStatus.CONFLICT, exception.getStatusCode());
                    return false;
                }
            };
            int success = 0;
            for (var result : pool.invokeAll(List.of(approve, approve))) {
                if (result.get()) success++;
            }
            assertEquals(1, success);
            assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM task_group_members WHERE group_id=? AND user_id=3 AND status='ACTIVE'", Integer.class, groupId));
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void httpRoutesValidateAndEnforceOldLinkAccess() throws Exception {
        MockMvc mvc = MockMvcBuilders.standaloneSetup(taskController, stepController, lifecycleController,
            groupController, invitationController)
            .setCustomArgumentResolvers(new AuthenticationPrincipalArgumentResolver()).build();
        identity(1L);
        mvc.perform(get("/api/groups/archived")).andExpect(status().isOk());
        GroupTaskResponse task = task(3L, "task");
        mvc.perform(post("/api/groups/" + groupId + "/tasks/" + task.getId() + "/steps")
            .contentType("application/json").content("{\"title\":\"\",\"stepOrder\":0}"))
            .andExpect(status().isBadRequest());
        mvc.perform(patch("/api/groups/" + groupId + "/tasks/" + task.getId() + "/status")
            .contentType("application/json").content("{\"status\":\"DONE\"}"))
            .andExpect(status().isOk());
        groups.leaveGroup(3L, groupId);
        identity(3L);
        mvc.perform(get("/api/groups/" + groupId + "/tasks/" + task.getId()))
            .andExpect(status().isNotFound());
        mvc.perform(get("/api/groups/" + groupId + "/tasks/" + task.getId() + "/steps"))
            .andExpect(status().isNotFound());
    }

    @Test
    void personalAndGroupDeadlineCanBeClearedWithoutTreatingOmissionAsClear() {
        LocalDateTime due = LocalDateTime.of(2026, 12, 5, 18, 0);
        var create = new com.qijx.aitodo.task.dto.TaskCreateRequest();
        create.setTitle("personal");
        create.setDueAt(due);
        Long personalId = personalTasks.createTask(1L, create).getId();
        var personalUpdate = new com.qijx.aitodo.task.dto.TaskUpdateRequest();
        personalUpdate.setDescription("keep deadline");
        personalTasks.updateTask(1L, personalId, personalUpdate);
        assertEquals(due, personalTaskMapper.selectById(personalId).getDueAt());
        personalUpdate.setClearDueAt(true);
        assertNull(personalTasks.updateTask(1L, personalId, personalUpdate).getDueAt());
        assertNull(personalTaskMapper.selectById(personalId).getDueAt());
        personalUpdate.setDueAt(due);
        error(400, () -> personalTasks.updateTask(1L, personalId, personalUpdate));
        personalUpdate.setClearDueAt(false);
        error(404, () -> personalTasks.updateTask(2L, personalId, personalUpdate));

        GroupTaskCreateRequest groupCreate = taskRequest(3L, "group");
        groupCreate.setDueAt(due);
        Long taskId = tasks.createGroupTask(1L, groupId, groupCreate).getId();
        GroupTaskUpdateRequest groupUpdate = new GroupTaskUpdateRequest();
        groupUpdate.setDescription("keep deadline");
        tasks.updateGroupTask(1L, groupId, taskId, groupUpdate);
        assertEquals(due, taskMapper.selectById(taskId).getDueAt());
        groupUpdate.setClearDueAt(true);
        assertNull(tasks.updateGroupTask(1L, groupId, taskId, groupUpdate).getDueAt());
        assertNull(taskMapper.selectById(taskId).getDueAt());
        groupUpdate.setDueAt(due);
        error(400, () -> tasks.updateGroupTask(1L, groupId, taskId, groupUpdate));
    }

    @Test
    void groupSearchFiltersAndOrderingAreAppliedBeforePagination() {
        GroupTaskResponse left = task(3L, "review departed");
        GroupTaskResponse unassigned = task(null, "review unassigned");
        GroupTaskResponse active = task(4L, "active task");
        groups.leaveGroup(3L, groupId);
        GroupTaskQuery query = new GroupTaskQuery();
        query.setAssigneeFilter("LEFT");
        query.setKeyword("review");
        assertEquals(left.getId(), tasks.listGroupTasks(1L, groupId, 1L, 10L, query).getRecords().get(0).getId());
        query.setAssigneeFilter("UNASSIGNED");
        assertEquals(unassigned.getId(), tasks.listGroupTasks(1L, groupId, 1L, 10L, query).getRecords().get(0).getId());
        query.setKeyword("");
        query.setAssigneeFilter("MEMBER");
        query.setAssigneeId(4L);
        assertEquals(active.getId(), tasks.listGroupTasks(1L, groupId, 1L, 10L, query).getRecords().get(0).getId());
        query.setStatus("DONE");
        assertEquals(0, tasks.listGroupTasks(1L, groupId, 1L, 10L, query).getTotal());
        query = new GroupTaskQuery();
        query.setSortBy("PRIORITY");
        GroupTaskUpdateRequest update = new GroupTaskUpdateRequest();
        update.setPriority("HIGH");
        update.setDueAt(LocalDateTime.of(2026, 12, 1, 12, 0));
        tasks.updateGroupTask(1L, groupId, active.getId(), update);
        assertEquals(active.getId(), tasks.listGroupTasks(1L, groupId, 1L, 1L, query).getRecords().get(0).getId());
        assertEquals(3, tasks.listGroupTasks(1L, groupId, 1L, 1L, query).getTotal());
        query.setSortBy("DUE_AT");
        query.setSortDirection("ASC");
        assertEquals(active.getId(), tasks.listGroupTasks(1L, groupId, 1L, 10L, query).getRecords().get(0).getId());
        GroupTaskQuery invalid = new GroupTaskQuery();
        invalid.setSortBy("title; DROP TABLE users");
        error(400, () -> tasks.listGroupTasks(1L, groupId, 1L, 10L, invalid));
    }

    @Test
    void myCollaborationsIncludeIndependentStepsAndExcludeFormerAndArchivedGroups() {
        GroupTaskResponse task = task(3L, "mine");
        GroupTaskResponse other = task(4L, "someone else's task");
        step(other.getId(), 3L, "my step");
        tasks.updateGroupTaskStatus(1L, groupId, other.getId(), statusRequest("DONE"));
        assertEquals(2, collaborations.listMine(3L, 1, 20).total());
        var item = collaborations.listMine(3L, 1, 20).records().stream()
            .filter(row -> "STEP".equals(row.getKind())).findFirst().orElseThrow();
        assertEquals("DONE", item.getTaskStatus());
        assertEquals(other.getId(), item.getTaskId());
        assertEquals("team", item.getGroupName());
        assertEquals(2, collaborations.listMine(3L, 1, 1).pages());
        groups.leaveGroup(3L, groupId);
        assertEquals(0, collaborations.listMine(3L, 1, 20).total());
        assertEquals(3L, taskMapper.selectById(task.getId()).getAssigneeId());
        lifecycle.archive(1L, groupId);
        assertEquals(0, collaborations.listMine(4L, 1, 20).total());
    }

    @Test
    void groupProfileUpdateHonorsRolesUniquenessAndArchiveState() {
        error(403, () -> groups.updateGroup(3L, groupId, new GroupUpdateRequest("no", null)));
        assertEquals("updated", groups.updateGroup(2L, groupId, new GroupUpdateRequest("updated", "description")).getName());
        error(400, () -> groups.updateGroup(1L, groupId, new GroupUpdateRequest("   ", null)));
        assertEquals("", groups.updateGroup(1L, groupId, new GroupUpdateRequest(null, "")).getDescription());
        GroupCreateRequest duplicate = new GroupCreateRequest();
        duplicate.setName("other");
        groups.createGroup(1L, duplicate);
        error(409, () -> groups.updateGroup(2L, groupId, new GroupUpdateRequest("other", null)));
        assertEquals("updated", groupMapper.selectById(groupId).getName());
        lifecycle.archive(1L, groupId);
        error(409, () -> groups.updateGroup(1L, groupId, new GroupUpdateRequest("no", null)));
    }

    @Test
    void taskCompletionAndReopeningNeverChangeStepStatus() {
        GroupTaskResponse task = task(3L, "task");
        GroupTaskStepResponse step = step(task.getId(), 3L, "unfinished");
        assertEquals(1, tasks.completionPreview(3L, groupId, task.getId()).unfinishedStepCount());
        tasks.updateGroupTaskStatus(3L, groupId, task.getId(), statusRequest("DONE"));
        assertFalse(stepMapper.selectById(step.getId()).getCompleted());
        tasks.updateGroupTaskStatus(3L, groupId, task.getId(), statusRequest("IN_PROGRESS"));
        assertFalse(stepMapper.selectById(step.getId()).getCompleted());

        var create = new com.qijx.aitodo.task.dto.TaskCreateRequest();
        create.setTitle("personal");
        Long personalId = personalTasks.createTask(1L, create).getId();
        var personalStep = new com.qijx.aitodo.task.entity.TaskStep();
        personalStep.setTaskId(personalId);
        personalStep.setTitle("unfinished");
        personalStep.setCompleted(false);
        personalStep.setCreatedAt(LocalDateTime.now());
        personalStep.setUpdatedAt(LocalDateTime.now());
        personalStepMapper.insert(personalStep);
        assertEquals(1, personalTasks.completionPreview(1L, personalId).unfinishedStepCount());
        var status = new com.qijx.aitodo.task.dto.TaskStatusUpdateRequest();
        status.setStatus("DONE");
        personalTasks.updateTaskStatus(1L, personalId, status);
        status.setStatus("IN_PROGRESS");
        personalTasks.updateTaskStatus(1L, personalId, status);
        assertFalse(personalStepMapper.selectById(personalStep.getId()).getCompleted());
        error(404, () -> personalTasks.completionPreview(2L, personalId));
    }

    @Test
    void httpContractsBindDeadlineClearFiltersCollaborationsAndGroupProfile() throws Exception {
        var personalController = new com.qijx.aitodo.task.controller.TaskController(personalTasks);
        MockMvc mvc = MockMvcBuilders.standaloneSetup(taskController, groupController,
                collaborationController, personalController)
            .setCustomArgumentResolvers(new AuthenticationPrincipalArgumentResolver()).build();
        GroupTaskResponse assigned = task(3L, "filter this task");
        identity(3L);
        mvc.perform(get("/api/group-collaborations/me")).andExpect(status().isOk())
            .andExpect(jsonPath("$.total").value(1));
        groups.leaveGroup(3L, groupId);
        mvc.perform(get("/api/group-collaborations/me")).andExpect(status().isOk())
            .andExpect(jsonPath("$.total").value(0));
        identity(1L);
        mvc.perform(get("/api/groups/" + groupId + "/tasks")
            .param("keyword", "filter").param("assigneeFilter", "LEFT").param("sortBy", "DUE_AT")
            .param("sortDirection", "ASC"))
            .andExpect(status().isOk()).andExpect(jsonPath("$.records[0].id").value(assigned.getId()));
        mvc.perform(patch("/api/groups/" + groupId).contentType("application/json")
            .content("{\"name\":\"HTTP name\",\"description\":\"HTTP description\"}"))
            .andExpect(status().isOk()).andExpect(jsonPath("$.name").value("HTTP name"));
        var create = new com.qijx.aitodo.task.dto.TaskCreateRequest();
        create.setTitle("HTTP personal");
        create.setDueAt(LocalDateTime.of(2026, 12, 5, 12, 0));
        Long personalId = personalTasks.createTask(1L, create).getId();
        mvc.perform(patch("/api/tasks/" + personalId).contentType("application/json")
            .content("{\"clearDueAt\":true}"))
            .andExpect(status().isOk());
        assertNull(personalTaskMapper.selectById(personalId).getDueAt());
        mvc.perform(patch("/api/tasks/" + personalId).contentType("application/json")
            .content("{\"clearDueAt\":true,\"dueAt\":\"2026-12-05T12:00:00\"}"))
            .andExpect(status().isBadRequest());
    }

    private void identity(Long userId) {
        SecurityContextHolder.getContext().setAuthentication(
            new UsernamePasswordAuthenticationToken(userId, null, List.of()));
    }

    private void addMember(Long userId, String role) {
        TaskGroupMember member = new TaskGroupMember();
        member.setGroupId(groupId);
        member.setUserId(userId);
        member.setRole(role);
        member.setStatus("ACTIVE");
        member.setMembershipVersion(1L);
        member.setJoinedAt(LocalDateTime.now());
        memberMapper.insert(member);
    }

    private GroupTaskResponse task(Long assigneeId, String title) {
        return tasks.createGroupTask(1L, groupId, taskRequest(assigneeId, title));
    }

    private GroupTaskCreateRequest taskRequest(Long assigneeId, String title) {
        GroupTaskCreateRequest request = new GroupTaskCreateRequest();
        request.setTitle(title);
        request.setAssigneeId(assigneeId);
        return request;
    }

    private GroupTaskStepResponse step(Long taskId, Long assigneeId, String title) {
        return steps.create(1L, groupId, taskId, stepRequest(assigneeId, title));
    }

    private GroupTaskStepCreateRequest stepRequest(Long assigneeId, String title) {
        GroupTaskStepCreateRequest request = new GroupTaskStepCreateRequest();
        request.setTitle(title);
        request.setAssigneeId(assigneeId);
        request.setStepOrder(0);
        return request;
    }

    private GroupTaskAssigneeUpdateRequest assignee(Long id) {
        GroupTaskAssigneeUpdateRequest request = new GroupTaskAssigneeUpdateRequest();
        request.setAssigneeId(id);
        return request;
    }

    private GroupTaskStatusUpdateRequest statusRequest(String status) {
        GroupTaskStatusUpdateRequest request = new GroupTaskStatusUpdateRequest();
        request.setStatus(status);
        return request;
    }

    private InvitationCreateRequest invite(String account) {
        InvitationCreateRequest request = new InvitationCreateRequest();
        request.setAccount(account);
        return request;
    }

    private void error(int expected, org.junit.jupiter.api.function.Executable action) {
        ResponseStatusException exception = assertThrows(ResponseStatusException.class, action);
        assertEquals(expected, exception.getStatusCode().value());
    }
}
