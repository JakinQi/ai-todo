package com.qijx.aitodo.group.service;

import java.time.LocalDateTime;
import java.time.Clock;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.web.server.ResponseStatusException;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.qijx.aitodo.group.dto.GroupTaskAssigneeUpdateRequest;
import com.qijx.aitodo.group.dto.GroupTaskCreateRequest;
import com.qijx.aitodo.group.dto.GroupTaskPageResponse;
import com.qijx.aitodo.group.dto.GroupTaskResponse;
import com.qijx.aitodo.group.dto.GroupTaskStatusUpdateRequest;
import com.qijx.aitodo.group.dto.GroupTaskUpdateRequest;
import com.qijx.aitodo.group.dto.GroupTaskQuery;
import com.qijx.aitodo.group.dto.GroupAssignmentChange;
import com.qijx.aitodo.common.dto.TaskCompletionPreview;
import com.qijx.aitodo.group.entity.GroupTaskStep;
import com.qijx.aitodo.group.mapper.GroupTaskStepMapper;
import com.qijx.aitodo.group.mapper.GroupTaskDependencyMapper;
import com.qijx.aitodo.group.entity.GroupTask;
import com.qijx.aitodo.group.entity.TaskGroup;
import com.qijx.aitodo.group.entity.TaskGroupMember;
import com.qijx.aitodo.group.mapper.GroupTaskMapper;
import com.qijx.aitodo.group.mapper.TaskGroupMapper;
import com.qijx.aitodo.group.mapper.TaskGroupMemberMapper;
import com.qijx.aitodo.user.entity.User;
import com.qijx.aitodo.user.mapper.UserMapper;

@Service
public class GroupTaskService {
    private final GroupTaskMapper groupTaskMapper;
    private final TaskGroupMapper taskGroupMapper;
    private final TaskGroupMemberMapper taskGroupMemberMapper;
    private final UserMapper userMapper;
    private final GroupAccessService access;
    private final GroupTaskStepMapper steps;
    private final GroupNotificationService notifications;
    private final Clock clock;
    private final GroupTaskDependencyMapper dependencies;

    public GroupTaskService(GroupTaskMapper groupTaskMapper, TaskGroupMapper taskGroupMapper,
                            TaskGroupMemberMapper taskGroupMemberMapper, UserMapper userMapper,
                            GroupAccessService access, GroupTaskStepMapper steps,
                            GroupNotificationService notifications, Clock clock, GroupTaskDependencyMapper dependencies){
        this.groupTaskMapper = groupTaskMapper;
        this.taskGroupMapper = taskGroupMapper;
        this.taskGroupMemberMapper = taskGroupMemberMapper;
        this.userMapper = userMapper;
        this.access = access;
        this.steps = steps;
        this.notifications = notifications;
        this.clock = clock;
        this.dependencies = dependencies;
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public GroupTaskResponse createGroupTask(Long creatorId, Long groupId, GroupTaskCreateRequest request){
        TaskGroup group = access.lockActiveGroup(groupId);

        if(group == null){
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "该工作组不存在");
        }

        TaskGroupMember creatorMembership = taskGroupMemberMapper.selectOne(
            new LambdaQueryWrapper<TaskGroupMember>()
                    .eq(TaskGroupMember::getGroupId, groupId)
                    .eq(TaskGroupMember::getUserId, creatorId)
                    .eq(TaskGroupMember::getStatus, "ACTIVE")
        );

        if(creatorMembership == null){
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "创建者不在当前组内");
        }

        if(!"OWNER".equals(creatorMembership.getRole()) && !"ADMIN".equals(creatorMembership.getRole())){
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "只有负责人和管理员可以创建任务");
        }

        if(request.getAssigneeId() != null){
            TaskGroupMember assigneeMembership = taskGroupMemberMapper.selectOne(
            new LambdaQueryWrapper<TaskGroupMember>()
                    .eq(TaskGroupMember::getGroupId, groupId)
                    .eq(TaskGroupMember::getUserId, request.getAssigneeId())
                    .eq(TaskGroupMember::getStatus, "ACTIVE")
            );

            if(assigneeMembership == null){
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "负责人不属于该小组");
            }
        }

        GroupTask task = new GroupTask();

        LocalDateTime now = LocalDateTime.now();

        task.setGroupId(groupId);
        task.setCreatorId(creatorId);
        task.setAssigneeId(request.getAssigneeId());
        task.setTitle(request.getTitle());
        task.setDescription(request.getDescription());
        task.setStatus("TODO");
        task.setPriority(resolvePriority(request.getPriority()));
        task.setDueAt(request.getDueAt());
        task.setCreatedAt(now);
        task.setUpdatedAt(now);

        int insertedRows = groupTaskMapper.insert(task);

        if(insertedRows != 1){
            throw new IllegalStateException("添加团队任务失败");
        }

        notifications.notifyAssignmentChanges(group, java.util.List.of(new GroupAssignmentChange(
            "TASK", task.getId(), task.getId(), task.getTitle(), task.getTitle(), null, task.getAssigneeId(), false)));

        return toResponse(task);
    }

    public GroupTaskPageResponse listGroupTasks(Long userId, Long groupId, Long page, Long size){        
        return listGroupTasks(userId, groupId, page, size, new GroupTaskQuery());
    }

    public GroupTaskPageResponse listGroupTasks(Long userId, Long groupId, Long page, Long size, GroupTaskQuery query){
        if(page == null || page < 1){
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "查询页不能小于1");
        }

        if(size == null || size < 1 || size > 50){
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "查询页大小不能小于1或者大于50");
        }

        access.requireReadable(userId, groupId);

        Page<GroupTaskResponse> pageRequest = new Page<>(page, size);

        normalizeQuery(query, groupId);
        Page<GroupTaskResponse> taskPage = groupTaskMapper.selectGroupTaskPage(pageRequest, groupId, query);

        GroupTaskPageResponse response = new GroupTaskPageResponse();

        response.setRecords(taskPage.getRecords());
        response.setPage(taskPage.getCurrent());
        response.setSize(taskPage.getSize());
        response.setTotal(taskPage.getTotal());
        response.setPages(taskPage.getPages());

        return response;
    }

    public GroupTaskResponse getGroupTaskDetail(Long userId, Long groupId, Long taskId){
        access.requireReadable(userId, groupId);

        GroupTaskResponse response = groupTaskMapper.selectGroupTaskDetail(groupId, taskId);

        if(response == null){
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "任务不存在");
        }

        return response;
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public GroupTaskResponse updateGroupTask(Long userId, Long groupId, Long taskId, GroupTaskUpdateRequest request){
        access.lockActiveGroup(groupId);
        if (Boolean.TRUE.equals(request.getClearDueAt()) && request.getDueAt() != null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "不能同时设置和清除截止时间");
        }
        TaskGroupMember membership = findGroupMember(userId, groupId);

        ensureAdminOrOwner(membership);

        GroupTask task = findGroupTask(groupId, taskId);

        if(request.getTitle() != null){
            String normalizedTitle = request.getTitle().trim();

            if(normalizedTitle.isBlank()){
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "标题不能设为空");
            }

            task.setTitle(normalizedTitle);
        }

        if(request.getDescription() != null){
            task.setDescription(request.getDescription());
        }

        if(request.getPriority() != null){
            String normalizedPriority = resolvePriority(request.getPriority());

            task.setPriority(normalizedPriority);
        }

        if (Boolean.TRUE.equals(request.getClearDueAt())) {
            task.setDueAt(null);
        } else if(request.getDueAt() != null){
            task.setDueAt(request.getDueAt());
        }

        LocalDateTime now = LocalDateTime.now();

        task.setUpdatedAt(now);

        LambdaUpdateWrapper<GroupTask> update = new LambdaUpdateWrapper<GroupTask>()
            .eq(GroupTask::getId, taskId).eq(GroupTask::getGroupId, groupId);
        if (Boolean.TRUE.equals(request.getClearDueAt())) {
            update.set(GroupTask::getDueAt, null);
        }
        int updatedRows = groupTaskMapper.update(task, update);

        if(updatedRows != 1){
            throw new ResponseStatusException(HttpStatus.CONFLICT, "更新失败，任务状态可能已经发生变化");
        }

        return toResponse(task);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void deleteGroupTask(Long operatorId, Long groupId, Long taskId){
        access.lockActiveGroup(groupId);
        TaskGroupMember membership = findGroupMember(operatorId, groupId);

        ensureAdminOrOwner(membership);

        GroupTask task = findGroupTask(groupId, taskId);

        int deleteRows = groupTaskMapper.deleteById(task.getId());

        if(deleteRows != 1){
            throw new ResponseStatusException(HttpStatus.CONFLICT, "删除任务失败，任务状态可能已经发生变化");
        }
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public GroupTaskResponse updateGroupTaskStatus(Long operatorId, Long groupId, Long taskId, GroupTaskStatusUpdateRequest request){
        access.lockActiveGroup(groupId);
        TaskGroupMember membership = findGroupMember(operatorId, groupId);

        GroupTask task = findGroupTask(groupId, taskId);

        ensureCanUpdateStatus(operatorId, membership, task);

        String normalizedStatus = resolveStatus(request.getStatus());

        if (!normalizedStatus.equals(task.getStatus())) {
            if ("DONE".equals(normalizedStatus)) {
                task.setCompletedAt(LocalDateTime.now(clock));
            } else {
                task.setCompletedAt(null);
            }
        }
        task.setStatus(normalizedStatus);

        LocalDateTime now = LocalDateTime.now();
        task.setUpdatedAt(now);

        LambdaUpdateWrapper<GroupTask> statusUpdate = new LambdaUpdateWrapper<GroupTask>()
            .eq(GroupTask::getId, taskId).eq(GroupTask::getGroupId, groupId)
            .set(GroupTask::getStatus, normalizedStatus).set(GroupTask::getCompletedAt, task.getCompletedAt())
            .set(GroupTask::getUpdatedAt, now);
        int updatedRows = groupTaskMapper.update(null, statusUpdate);

        if(updatedRows != 1){
            throw new ResponseStatusException(HttpStatus.CONFLICT, "更新失败，任务状态可能已经发生变化");
        }

        return toResponse(task);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public GroupTaskResponse updateGroupTaskAssignee(Long operatorId, Long groupId, Long taskId, GroupTaskAssigneeUpdateRequest request){
        TaskGroup group = access.lockActiveGroup(groupId);
        TaskGroupMember operatorMembership = findGroupMember(operatorId, groupId);

        ensureAdminOrOwner(operatorMembership);

        GroupTask task = findGroupTask(groupId, taskId);

        access.validateAssignee(groupId, request.getAssigneeId());
        Long previousAssigneeId = task.getAssigneeId();
        if (java.util.Objects.equals(previousAssigneeId, request.getAssigneeId())) {
            return toResponse(task);
        }

        LocalDateTime now = LocalDateTime.now();

        int updatedRows;

        if(request.getAssigneeId() != null){
            TaskGroupMember assigneeMembership = findGroupMember(request.getAssigneeId(), groupId);

            task.setAssigneeId(assigneeMembership.getUserId());
            task.setUpdatedAt(now);

            updatedRows = groupTaskMapper.updateById(task);
        }else{
            LambdaUpdateWrapper<GroupTask> updateWrapper = 
                new LambdaUpdateWrapper<GroupTask>()
                    .eq(GroupTask::getId, taskId)
                    .eq(GroupTask::getGroupId, groupId)
                    .set(GroupTask::getAssigneeId, null)
                    .set(GroupTask::getUpdatedAt, now);

            updatedRows = groupTaskMapper.update(null, updateWrapper);

            task.setAssigneeId(null);
            task.setUpdatedAt(now);
        }

        if(updatedRows != 1){
            throw new ResponseStatusException(HttpStatus.CONFLICT, "更新失败，任务状态可能已经发生变化");
        }

        notifications.notifyAssignmentChanges(group, java.util.List.of(new GroupAssignmentChange(
            "TASK", task.getId(), task.getId(), task.getTitle(), task.getTitle(),
            previousAssigneeId, task.getAssigneeId(), false)));

        return toResponse(task);
    }

    private String resolvePriority(String priority){
        if(priority == null || priority.isBlank()){
            return "MEDIUM";
        }

        String normalizedPriority = priority.trim();

        if("LOW".equals(normalizedPriority) || "MEDIUM".equals(normalizedPriority) || "HIGH".equals(normalizedPriority)){
            return normalizedPriority;
        }else{
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "任务优先级不正确");
        }
    }

    public TaskCompletionPreview completionPreview(Long userId, Long groupId, Long taskId) {
        access.requireReadable(userId, groupId);
        findGroupTask(groupId, taskId);
        long unfinished = steps.selectCount(new LambdaQueryWrapper<GroupTaskStep>()
            .eq(GroupTaskStep::getGroupTaskId, taskId).eq(GroupTaskStep::getCompleted, false));
        return new TaskCompletionPreview(taskId, unfinished);
    }

    private void normalizeQuery(GroupTaskQuery query, Long groupId) {
        if (query.getKeyword() != null) {
            query.setKeyword(query.getKeyword().trim());
        }
        if (query.getStatus() != null && !query.getStatus().isBlank()) {
            query.setStatus(resolveStatus(query.getStatus()));
        } else {
            query.setStatus(null);
        }
        if (query.getAssigneeFilter() == null || !java.util.List.of("ALL", "MEMBER", "UNASSIGNED", "LEFT").contains(query.getAssigneeFilter())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "负责人筛选不合法");
        }
        if ("MEMBER".equals(query.getAssigneeFilter())) {
            if (query.getAssigneeId() == null || access.findMembership(query.getAssigneeId(), groupId) == null) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "请选择该组成员");
            }
        } else if (query.getAssigneeId() != null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "成员 ID 只能与 MEMBER 筛选一起使用");
        }
        if (query.getSortBy() == null || query.getSortDirection() == null
            || !java.util.List.of("CREATED_AT", "DUE_AT", "PRIORITY").contains(query.getSortBy())
            || !java.util.List.of("ASC", "DESC").contains(query.getSortDirection())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "排序参数不合法");
        }
    }

    private String resolveStatus(String status){
        if(status == null || status.isBlank()){
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "任务状态不能为空");
        }

        String normalizedStatus = status.trim();

        if(!"TODO".equals(normalizedStatus) && !"IN_PROGRESS".equals(normalizedStatus) && !"DONE".equals(normalizedStatus)){
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "任务状态错误");
        }

        return normalizedStatus;
    }

    private TaskGroupMember findGroupMember(Long userId, Long groupId){
        return access.requireMember(userId, groupId);
    }

    private GroupTask findGroupTask(Long groupId, Long taskId){
        GroupTask task = groupTaskMapper.selectOne(
            new LambdaQueryWrapper<GroupTask>()
                    .eq(GroupTask::getGroupId, groupId)
                    .eq(GroupTask::getId, taskId)
        );

        if(task == null){
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "该任务不存在");
        }

        return task;
    }

    private void ensureAdminOrOwner(TaskGroupMember membership){
        if(!"ADMIN".equals(membership.getRole()) && !"OWNER".equals(membership.getRole())){
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "仅负责人和管理员可以进行该操作");
        }
    }

    private void ensureCanUpdateStatus(Long operatorId, TaskGroupMember membership, GroupTask task){
        if(!"ADMIN".equals(membership.getRole()) && !"OWNER".equals(membership.getRole())){
            if(!operatorId.equals(task.getAssigneeId())){
                throw new ResponseStatusException(HttpStatus.FORBIDDEN, "权限不足");
            }
        }
    }

    private GroupTaskResponse toResponse(GroupTask task){
        User creator = userMapper.selectById(task.getCreatorId());

        if(creator == null){
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "任务创建者不存在");
        }

        GroupTaskResponse response = new GroupTaskResponse();

        response.setId(task.getId());
        response.setGroupId(task.getGroupId());
        response.setCreatorId(task.getCreatorId());
        response.setCreatorName(creator.getUsername());
        response.setAssigneeId(task.getAssigneeId());
        response.setTitle(task.getTitle());
        response.setDescription(task.getDescription());
        response.setStatus(task.getStatus());
        long blockers = 0;
        if (!"DONE".equals(task.getStatus())) {
            blockers = dependencies.countBlockers(task.getGroupId(), task.getId());
        }
        response.setBlocked(blockers > 0);
        response.setBlockerCount(blockers);
        response.setPriority(task.getPriority());
        response.setDueAt(task.getDueAt());
        response.setCreatedAt(task.getCreatedAt());
        response.setUpdatedAt(task.getUpdatedAt());

        if(task.getAssigneeId() != null){
            User assignee = userMapper.selectById(task.getAssigneeId());

            if(assignee == null){
                throw new ResponseStatusException(HttpStatus.NOT_FOUND, "任务负责人不存在");
            }

            response.setAssigneeName(assignee.getUsername());
            TaskGroupMember assignedMember = access.findMembership(task.getAssigneeId(), task.getGroupId());
            response.setAssigneeLeft(assignedMember == null || !"ACTIVE".equals(assignedMember.getStatus()));
        }

        return response;
    }
}
