package com.qijx.aitodo.group.service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDateTime;
import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.qijx.aitodo.group.dto.*;
import com.qijx.aitodo.group.entity.*;
import com.qijx.aitodo.group.mapper.*;

@Service
public class GroupWorkloadService {
    private final GroupTaskMapper tasks;
    private final GroupTaskStepMapper steps;
    private final TaskGroupMemberMapper members;

    public GroupWorkloadService(GroupTaskMapper tasks, GroupTaskStepMapper steps, TaskGroupMemberMapper members) {
        this.tasks = tasks;
        this.steps = steps;
        this.members = members;
    }

    public GroupWorkloadResponse find(Long groupId, Long userId) {
        List<GroupTask> groupTasks = tasks.selectList(new LambdaQueryWrapper<GroupTask>()
            .eq(GroupTask::getGroupId, groupId).orderByAsc(GroupTask::getId));
        List<GroupWorkloadResponse.TaskItem> taskItems = new ArrayList<>();
        List<GroupWorkloadResponse.StepItem> stepItems = new ArrayList<>();
        List<Long> taskIds = new ArrayList<>();
        Map<Long, String> titles = new HashMap<>();
        for (GroupTask task : groupTasks) {
            taskIds.add(task.getId());
            titles.put(task.getId(), task.getTitle());
            if (userId.equals(task.getAssigneeId()) &&
                ("TODO".equals(task.getStatus()) || "IN_PROGRESS".equals(task.getStatus()))) {
                taskItems.add(new GroupWorkloadResponse.TaskItem(task.getId(), task.getTitle(),
                    task.getStatus(), task.getUpdatedAt()));
            }
        }
        if (!taskIds.isEmpty()) {
            List<GroupTaskStep> assignedSteps = steps.selectList(new LambdaQueryWrapper<GroupTaskStep>()
                .in(GroupTaskStep::getGroupTaskId, taskIds).eq(GroupTaskStep::getAssigneeId, userId)
                .eq(GroupTaskStep::getCompleted, false).orderByAsc(GroupTaskStep::getId));
            for (GroupTaskStep step : assignedSteps) {
                stepItems.add(new GroupWorkloadResponse.StepItem(step.getId(), step.getGroupTaskId(),
                    titles.get(step.getGroupTaskId()), step.getTitle(), step.getUpdatedAt()));
            }
        }
        TaskGroupMember membership = members.selectOne(new LambdaQueryWrapper<TaskGroupMember>()
            .eq(TaskGroupMember::getGroupId, groupId).eq(TaskGroupMember::getUserId, userId));
        String version = "none";
        if (membership != null) {
            version = String.valueOf(membership.getMembershipVersion());
        }
        String snapshot = hash(groupId + ":" + userId + ":" + version + ":" + taskItems + ":" + stepItems);
        return new GroupWorkloadResponse(groupId, userId, snapshot, taskItems, stepItems);
    }

    public void validateSelection(GroupWorkloadResponse current, GroupRecoveryRequest request) {
        if (request == null || !current.snapshot().equals(request.snapshot())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "任务或步骤已变化，请刷新恢复清单");
        }
        Set<Long> taskIds = new HashSet<>();
        Set<Long> stepIds = new HashSet<>();
        for (var task : current.tasks()) {
            taskIds.add(task.id());
        }
        for (var step : current.steps()) {
            stepIds.add(step.id());
        }
        validateIds(taskIds, request.restoreTaskIds());
        validateIds(stepIds, request.restoreStepIds());
    }

    // Caller holds the group row lock; membership activation and these changes share one transaction.
    public void applyRecovery(GroupWorkloadResponse current, GroupRecoveryRequest request) {
        validateSelection(current, request);
        LocalDateTime now = LocalDateTime.now();
        for (var task : current.tasks()) {
            if (!request.restoreTaskIds().contains(task.id())) {
                int changed = tasks.update(null, new LambdaUpdateWrapper<GroupTask>()
                    .eq(GroupTask::getId, task.id()).eq(GroupTask::getGroupId, current.groupId())
                    .eq(GroupTask::getAssigneeId, current.userId()).in(GroupTask::getStatus, "TODO", "IN_PROGRESS")
                    .set(GroupTask::getAssigneeId, null).set(GroupTask::getUpdatedAt, now));
                requireChanged(changed);
            }
        }
        for (var step : current.steps()) {
            if (!request.restoreStepIds().contains(step.id())) {
                int changed = steps.update(null, new LambdaUpdateWrapper<GroupTaskStep>()
                    .eq(GroupTaskStep::getId, step.id()).eq(GroupTaskStep::getAssigneeId, current.userId())
                    .eq(GroupTaskStep::getCompleted, false)
                    .set(GroupTaskStep::getAssigneeId, null).set(GroupTaskStep::getUpdatedAt, now));
                requireChanged(changed);
            }
        }
    }

    private void validateIds(Set<Long> candidates, List<Long> selected) {
        if (selected == null || selected.stream().anyMatch(Objects::isNull) || new HashSet<>(selected).size() != selected.size()
            || !candidates.containsAll(selected)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "恢复项必须是当前候选项且不能重复");
        }
    }

    private void requireChanged(int rows) {
        if (rows != 1) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "分配已变化，请刷新后重试");
        }
    }

    private String hash(String value) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                .digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException(exception);
        }
    }
}
