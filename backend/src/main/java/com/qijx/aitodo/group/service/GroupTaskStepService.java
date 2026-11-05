package com.qijx.aitodo.group.service;

import java.time.LocalDateTime;
import java.time.Clock;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.web.server.ResponseStatusException;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.qijx.aitodo.group.dto.*;
import com.qijx.aitodo.group.entity.*;
import com.qijx.aitodo.group.mapper.*;

@Service
public class GroupTaskStepService {
    private final GroupTaskMapper tasks;
    private final GroupTaskStepMapper steps;
    private final GroupAccessService access;
    private final GroupNotificationService notifications;
    private final Clock clock;

    public GroupTaskStepService(GroupTaskMapper tasks, GroupTaskStepMapper steps, GroupAccessService access,
            GroupNotificationService notifications, Clock clock) {
        this.tasks = tasks;
        this.steps = steps;
        this.access = access;
        this.notifications = notifications;
        this.clock = clock;
    }

    public List<GroupTaskStepResponse> list(Long userId, Long groupId, Long taskId) {
        access.requireReadable(userId, groupId);
        findTask(groupId, taskId);
        return steps.selectResponses(groupId, taskId);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public GroupTaskStepResponse create(Long userId, Long groupId, Long taskId, GroupTaskStepCreateRequest request) {
        TaskGroup group = access.lockActiveGroup(groupId);
        TaskGroupMember member = access.requireMember(userId, groupId);
        GroupTask task = findTask(groupId, taskId);
        ensureCanManage(member, task);
        access.validateAssignee(groupId, request.getAssigneeId());
        GroupTaskStep step = new GroupTaskStep();
        step.setGroupTaskId(taskId);
        step.setCreatorId(userId);
        step.setAssigneeId(request.getAssigneeId());
        step.setTitle(request.getTitle().trim());
        step.setCompleted(false);
        step.setStepOrder(request.getStepOrder());
        step.setCreatedAt(LocalDateTime.now());
        step.setUpdatedAt(step.getCreatedAt());
        requireChanged(steps.insert(step));
        notifications.notifyAssignmentChanges(group, List.of(new GroupAssignmentChange(
            "STEP", step.getId(), taskId, task.getTitle(), step.getTitle(), null, step.getAssigneeId(), false)));
        return response(groupId, taskId, step.getId());
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public GroupTaskStepResponse update(Long userId, Long groupId, Long taskId, Long stepId,
                                        GroupTaskStepUpdateRequest request) {
        access.lockActiveGroup(groupId);
        TaskGroupMember member = access.requireMember(userId, groupId);
        GroupTask task = findTask(groupId, taskId);
        ensureCanManage(member, task);
        GroupTaskStep step = findStep(taskId, stepId);
        if (request.title() != null) {
            if (request.title().isBlank()) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "步骤标题不能为空");
            }
            step.setTitle(request.title().trim());
        }
        if (request.stepOrder() != null) {
            step.setStepOrder(request.stepOrder());
        }
        step.setUpdatedAt(LocalDateTime.now());
        requireChanged(steps.updateById(step));
        return response(groupId, taskId, stepId);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public GroupTaskStepResponse assign(Long userId, Long groupId, Long taskId, Long stepId,
                                        GroupTaskAssigneeUpdateRequest request) {
        TaskGroup group = access.lockActiveGroup(groupId);
        TaskGroupMember member = access.requireMember(userId, groupId);
        GroupTask task = findTask(groupId, taskId);
        ensureCanManage(member, task);
        GroupTaskStep step = findStep(taskId, stepId);
        access.validateAssignee(groupId, request.getAssigneeId());
        if (java.util.Objects.equals(step.getAssigneeId(), request.getAssigneeId())) {
            return response(groupId, taskId, stepId);
        }
        requireChanged(steps.update(null, new LambdaUpdateWrapper<GroupTaskStep>()
            .eq(GroupTaskStep::getId, stepId).eq(GroupTaskStep::getGroupTaskId, taskId)
            .set(GroupTaskStep::getAssigneeId, request.getAssigneeId())
            .set(GroupTaskStep::getUpdatedAt, LocalDateTime.now())));
        notifications.notifyAssignmentChanges(group, List.of(new GroupAssignmentChange(
            "STEP", stepId, taskId, task.getTitle(), step.getTitle(), step.getAssigneeId(),
            request.getAssigneeId(), false)));
        return response(groupId, taskId, stepId);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public GroupTaskStepResponse complete(Long userId, Long groupId, Long taskId, Long stepId,
                                          GroupTaskStepStatusRequest request) {
        access.lockActiveGroup(groupId);
        TaskGroupMember member = access.requireMember(userId, groupId);
        GroupTask task = findTask(groupId, taskId);
        GroupTaskStep step = findStep(taskId, stepId);
        if (!canManage(member, task) && !userId.equals(step.getAssigneeId())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "只能执行自己负责的步骤");
        }
        if (!request.completed().equals(step.getCompleted())) {
            if (request.completed()) {
                step.setCompletedAt(LocalDateTime.now(clock));
            } else {
                step.setCompletedAt(null);
            }
        }
        step.setCompleted(request.completed());
        step.setUpdatedAt(LocalDateTime.now());
        requireChanged(steps.update(null, new LambdaUpdateWrapper<GroupTaskStep>()
            .eq(GroupTaskStep::getId, stepId).eq(GroupTaskStep::getGroupTaskId, taskId)
            .set(GroupTaskStep::getCompleted, step.getCompleted()).set(GroupTaskStep::getCompletedAt, step.getCompletedAt())
            .set(GroupTaskStep::getUpdatedAt, step.getUpdatedAt())));
        return response(groupId, taskId, stepId);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void delete(Long userId, Long groupId, Long taskId, Long stepId) {
        access.lockActiveGroup(groupId);
        TaskGroupMember member = access.requireMember(userId, groupId);
        ensureCanManage(member, findTask(groupId, taskId));
        findStep(taskId, stepId);
        requireChanged(steps.deleteById(stepId));
    }

    private boolean canManage(TaskGroupMember member, GroupTask task) {
        return "OWNER".equals(member.getRole()) || "ADMIN".equals(member.getRole())
            || member.getUserId().equals(task.getAssigneeId());
    }

    private void ensureCanManage(TaskGroupMember member, GroupTask task) {
        if (!canManage(member, task)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "仅管理员或该任务负责人可以管理步骤");
        }
    }

    private GroupTask findTask(Long groupId, Long taskId) {
        GroupTask task = tasks.selectOne(new LambdaQueryWrapper<GroupTask>()
            .eq(GroupTask::getId, taskId).eq(GroupTask::getGroupId, groupId));
        if (task == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "任务不存在");
        }
        return task;
    }

    private GroupTaskStep findStep(Long taskId, Long stepId) {
        GroupTaskStep step = steps.selectOne(new LambdaQueryWrapper<GroupTaskStep>()
            .eq(GroupTaskStep::getId, stepId).eq(GroupTaskStep::getGroupTaskId, taskId));
        if (step == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "步骤不存在");
        }
        return step;
    }

    private GroupTaskStepResponse response(Long groupId, Long taskId, Long stepId) {
        return steps.selectResponses(groupId, taskId).stream()
            .filter(step -> stepId.equals(step.getId())).findFirst().orElseThrow();
    }

    private void requireChanged(int rows) {
        if (rows != 1) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "步骤已变化，请刷新后重试");
        }
    }
}
