package com.qijx.aitodo.group.service;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.qijx.aitodo.group.dto.GroupTaskDependencyResponse;
import com.qijx.aitodo.group.dto.GroupTaskDependencyResponse.*;
import com.qijx.aitodo.group.entity.*;
import com.qijx.aitodo.group.mapper.*;

@Service
public class GroupTaskDependencyService {
    private final GroupTaskDependencyMapper dependencies;
    private final GroupTaskMapper tasks;
    private final GroupAccessService access;
    private final Clock clock;

    public GroupTaskDependencyService(GroupTaskDependencyMapper dependencies, GroupTaskMapper tasks,
            GroupAccessService access, Clock clock) {
        this.dependencies = dependencies;
        this.tasks = tasks;
        this.access = access;
        this.clock = clock;
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public GroupTaskDependencyResponse get(Long userId, Long groupId, Long taskId) {
        access.requireReadable(userId, groupId);
        requireTask(groupId, taskId);
        return describe(groupId, taskId);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void put(Long userId, Long groupId, Long taskId, Long prerequisiteId, String reason) {
        // All task/dependency writes share the existing group lock, including opposing concurrent edges.
        access.lockActiveGroup(groupId);
        access.ensureManager(access.requireMember(userId, groupId));
        requireTask(groupId, taskId);
        requireTask(groupId, prerequisiteId);
        if (taskId.equals(prerequisiteId)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "任务不能依赖自己");
        }
        String normalized = "";
        if (reason != null) {
            normalized = reason.trim();
        }
        if (normalized.length() > 200) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "依赖原因不能超过200个字符");
        }
        List<GroupTaskDependency> edges = edges(groupId);
        for (GroupTaskDependency edge : edges) {
            if (taskId.equals(edge.getTaskId()) && prerequisiteId.equals(edge.getPrerequisiteTaskId())) {
                if (!normalized.equals(edge.getReason())) {
                    edge.setReason(normalized);
                    edge.setUpdatedAt(LocalDateTime.now(clock));
                    dependencies.updateById(edge);
                }
                return;
            }
        }
        Map<Long, List<Long>> upstream = new HashMap<>();
        for (GroupTaskDependency edge : edges) {
            upstream.computeIfAbsent(edge.getTaskId(), key -> new ArrayList<>()).add(edge.getPrerequisiteTaskId());
        }
        if (reachable(prerequisiteId, taskId, upstream)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "该依赖会形成循环，请调整前置任务");
        }
        LocalDateTime now = LocalDateTime.now(clock);
        GroupTaskDependency edge = new GroupTaskDependency();
        edge.setGroupId(groupId);
        edge.setTaskId(taskId);
        edge.setPrerequisiteTaskId(prerequisiteId);
        edge.setReason(normalized);
        edge.setCreatedAt(now);
        edge.setUpdatedAt(now);
        dependencies.insert(edge);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void remove(Long userId, Long groupId, Long taskId, Long prerequisiteId) {
        access.lockActiveGroup(groupId);
        access.ensureManager(access.requireMember(userId, groupId));
        requireTask(groupId, taskId);
        requireTask(groupId, prerequisiteId);
        dependencies.delete(new LambdaQueryWrapper<GroupTaskDependency>()
            .eq(GroupTaskDependency::getGroupId, groupId).eq(GroupTaskDependency::getTaskId, taskId)
            .eq(GroupTaskDependency::getPrerequisiteTaskId, prerequisiteId));
    }

    private GroupTask requireTask(Long groupId, Long taskId) {
        if (taskId == null || taskId < 1) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "任务编号不合法");
        }
        GroupTask task = tasks.selectOne(new LambdaQueryWrapper<GroupTask>()
            .eq(GroupTask::getId, taskId).eq(GroupTask::getGroupId, groupId));
        if (task == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "该工作组内不存在此任务");
        }
        return task;
    }

    private List<GroupTaskDependency> edges(Long groupId) {
        return dependencies.selectList(new LambdaQueryWrapper<GroupTaskDependency>()
            .eq(GroupTaskDependency::getGroupId, groupId).orderByAsc(GroupTaskDependency::getId));
    }

    private boolean reachable(Long start, Long target, Map<Long, List<Long>> graph) {
        Set<Long> visited = new HashSet<>();
        Deque<Long> pending = new ArrayDeque<>();
        pending.add(start);
        while (!pending.isEmpty()) {
            Long id = pending.removeFirst();
            if (id.equals(target)) {
                return true;
            }
            if (visited.add(id)) {
                pending.addAll(graph.getOrDefault(id, List.of()));
            }
        }
        return false;
    }

    private GroupTaskDependencyResponse describe(Long groupId, Long taskId) {
        Map<Long, GroupTask> groupTasks = new HashMap<>();
        for (GroupTask task : tasks.selectList(new LambdaQueryWrapper<GroupTask>().eq(GroupTask::getGroupId, groupId))) {
            groupTasks.put(task.getId(), task);
        }
        List<Prerequisite> prerequisites = new ArrayList<>();
        Set<Long> blocked = new HashSet<>();
        Map<Long, List<Long>> downstream = new HashMap<>();
        for (GroupTaskDependency edge : edges(groupId)) {
            GroupTask task = groupTasks.get(edge.getTaskId());
            GroupTask prerequisite = groupTasks.get(edge.getPrerequisiteTaskId());
            if (task == null || prerequisite == null) {
                continue;
            }
            boolean blocking = !"DONE".equals(task.getStatus()) && !"DONE".equals(prerequisite.getStatus());
            if (blocking) {
                blocked.add(task.getId());
            }
            if (taskId.equals(task.getId())) {
                prerequisites.add(new Prerequisite(prerequisite.getId(), prerequisite.getTitle(),
                    prerequisite.getStatus(), blocking, edge.getReason()));
            }
            downstream.computeIfAbsent(prerequisite.getId(), key -> new ArrayList<>()).add(task.getId());
        }
        List<Dependent> dependents = new ArrayList<>();
        Set<Long> visited = new HashSet<>();
        Deque<Long> queue = new ArrayDeque<>();
        Map<Long, Integer> distances = new HashMap<>();
        visited.add(taskId);
        distances.put(taskId, 0);
        queue.add(taskId);
        while (!queue.isEmpty()) {
            Long parent = queue.removeFirst();
            for (Long id : downstream.getOrDefault(parent, List.of())) {
                if (!visited.add(id)) {
                    continue;
                }
                int distance = distances.get(parent) + 1;
                distances.put(id, distance);
                queue.add(id);
                GroupTask task = groupTasks.get(id);
                dependents.add(new Dependent(id, task.getTitle(), task.getStatus(), distance, blocked.contains(id)));
            }
        }
        return new GroupTaskDependencyResponse(taskId, blocked.contains(taskId), prerequisites, dependents);
    }
}
