package com.qijx.aitodo.group.service;

import java.time.LocalDateTime;
import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.qijx.aitodo.group.dto.*;
import com.qijx.aitodo.group.entity.*;
import com.qijx.aitodo.group.mapper.*;

@Service
public class GroupAssignmentService {
    private final GroupAccessService access;
    private final GroupTaskMapper tasks;
    private final GroupTaskStepMapper steps;
    private final GroupNotificationService notifications;

    public GroupAssignmentService(GroupAccessService access, GroupTaskMapper tasks,
            GroupTaskStepMapper steps, GroupNotificationService notifications) {
        this.access = access;
        this.tasks = tasks;
        this.steps = steps;
        this.notifications = notifications;
    }

    public GroupAssignmentPageResponse list(Long userId, Long groupId, String kind, String assignment,
            long page, long size) {
        access.ensureManager(access.requireReadable(userId, groupId));
        if (kind == null || !List.of("ALL", "TASK", "STEP").contains(kind)
                || assignment == null || !List.of("ALL", "LEFT", "UNASSIGNED").contains(assignment)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "分配筛选条件不合法");
        }
        if (page < 1 || size < 1 || size > 50) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "页码至少为 1，每页数量应为 1 到 50");
        }
        Page<GroupAssignmentItemResponse> result = tasks.selectAssignmentItems(new Page<>(page, size),
            groupId, kind, assignment);
        return new GroupAssignmentPageResponse(result.getRecords(), result.getCurrent(), result.getSize(),
            result.getTotal(), result.getPages());
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public int assign(Long userId, Long groupId, GroupAssignmentBatchRequest request) {
        TaskGroup group = access.lockActiveGroup(groupId);
        access.ensureManager(access.requireMember(userId, groupId));
        if (request == null || request.assigneeId() == null || request.assigneeId() < 1
                || request.items() == null || request.items().isEmpty() || request.items().size() > 100) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "请选择负责人和 1 到 100 个事项");
        }
        access.validateAssignee(groupId, request.assigneeId());
        Set<String> selected = new HashSet<>();
        List<GroupAssignmentChange> changes = new ArrayList<>();
        for (var item : request.items()) {
            if (item == null || item.id() == null || item.id() < 1
                    || !("TASK".equals(item.kind()) || "STEP".equals(item.kind()))
                    || !selected.add(item.kind() + ":" + item.id())) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "事项类型、编号不合法或存在重复事项");
            }
            if ("TASK".equals(item.kind())) {
                GroupTask task = findTask(groupId, item.id());
                ensurePending(groupId, task.getAssigneeId(), item.expectedAssigneeId(),
                    "TODO".equals(task.getStatus()) || "IN_PROGRESS".equals(task.getStatus()));
                requireChanged(tasks.update(null, new LambdaUpdateWrapper<GroupTask>()
                    .eq(GroupTask::getId, task.getId()).eq(GroupTask::getGroupId, groupId)
                    .set(GroupTask::getAssigneeId, request.assigneeId())
                    .set(GroupTask::getUpdatedAt, LocalDateTime.now())));
                changes.add(new GroupAssignmentChange("TASK", task.getId(), task.getId(), task.getTitle(),
                    task.getTitle(), task.getAssigneeId(), request.assigneeId(), false));
            } else {
                GroupTaskStep step = steps.selectById(item.id());
                if (step == null) {
                    throw new ResponseStatusException(HttpStatus.NOT_FOUND, "步骤不存在");
                }
                GroupTask task = findTask(groupId, step.getGroupTaskId());
                ensurePending(groupId, step.getAssigneeId(), item.expectedAssigneeId(),
                    Boolean.FALSE.equals(step.getCompleted()));
                requireChanged(steps.update(null, new LambdaUpdateWrapper<GroupTaskStep>()
                    .eq(GroupTaskStep::getId, step.getId()).eq(GroupTaskStep::getGroupTaskId, task.getId())
                    .set(GroupTaskStep::getAssigneeId, request.assigneeId())
                    .set(GroupTaskStep::getUpdatedAt, LocalDateTime.now())));
                changes.add(new GroupAssignmentChange("STEP", step.getId(), task.getId(), task.getTitle(),
                    step.getTitle(), step.getAssigneeId(), request.assigneeId(), false));
            }
        }
        notifications.notifyAssignmentChanges(group, changes);
        return changes.size();
    }

    private GroupTask findTask(Long groupId, Long taskId) {
        GroupTask task = tasks.selectOne(new LambdaQueryWrapper<GroupTask>()
            .eq(GroupTask::getId, taskId).eq(GroupTask::getGroupId, groupId));
        if (task == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "任务不存在或不属于该工作组");
        }
        return task;
    }

    private void ensurePending(Long groupId, Long assigneeId, Long expectedAssigneeId, boolean unfinished) {
        if (!unfinished || !Objects.equals(assigneeId, expectedAssigneeId)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "事项状态或负责人已变化，请刷新分配清单");
        }
        if (assigneeId != null) {
            TaskGroupMember member = access.findMembership(assigneeId, groupId);
            if (member != null && "ACTIVE".equals(member.getStatus())) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "事项已有有效负责人，请刷新分配清单");
            }
        }
    }

    private void requireChanged(int rows) {
        if (rows != 1) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "分配未成功，请刷新后重试");
        }
    }
}
