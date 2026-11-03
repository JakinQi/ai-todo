package com.qijx.aitodo.group.service;

import java.time.LocalDateTime;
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
public class GroupRejoinService {
    private final GroupAccessService access;
    private final GroupWorkloadService workload;
    private final GroupNotificationService notifications;
    private final GroupRejoinRequestMapper requests;
    private final TaskGroupMemberMapper members;
    private final TaskGroupInvitationMapper invitations;

    public GroupRejoinService(GroupAccessService access, GroupWorkloadService workload,
            GroupNotificationService notifications, GroupRejoinRequestMapper requests,
            TaskGroupMemberMapper members, TaskGroupInvitationMapper invitations) {
        this.access = access;
        this.workload = workload;
        this.notifications = notifications;
        this.requests = requests;
        this.members = members;
        this.invitations = invitations;
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public GroupRejoinRequest apply(Long userId, Long groupId) {
        access.lockActiveGroup(groupId);
        requireFormerMember(userId, groupId);
        if (requests.selectCount(new LambdaQueryWrapper<GroupRejoinRequest>()
            .eq(GroupRejoinRequest::getGroupId, groupId).eq(GroupRejoinRequest::getUserId, userId)
            .eq(GroupRejoinRequest::getStatus, "PENDING")) > 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "已存在待处理申请");
        }
        GroupRejoinRequest request = new GroupRejoinRequest();
        request.setGroupId(groupId);
        request.setUserId(userId);
        request.setStatus("PENDING");
        request.setCreatedAt(LocalDateTime.now());
        requireChanged(requests.insert(request));
        notifications.notifyManagers(groupId, userId, "REJOIN_REQUESTED", request.getId(),
            "有成员申请重新加入工作组", java.util.Map.of("userId", userId));
        return request;
    }

    public List<GroupRejoinRequest> listMine(Long userId) {
        return requests.selectList(new LambdaQueryWrapper<GroupRejoinRequest>()
            .eq(GroupRejoinRequest::getUserId, userId).orderByDesc(GroupRejoinRequest::getId).last("LIMIT 100"));
    }

    public List<GroupFormerMemberResponse> listFormerMembers(Long operatorId, Long groupId) {
        access.ensureActive(access.findGroup(groupId));
        access.ensureManager(access.requireMember(operatorId, groupId));
        return members.selectFormerMembers(groupId);
    }

    public List<GroupRejoinRequest> listPending(Long operatorId, Long groupId) {
        access.ensureActive(access.findGroup(groupId));
        access.ensureManager(access.requireMember(operatorId, groupId));
        return requests.selectList(new LambdaQueryWrapper<GroupRejoinRequest>()
            .eq(GroupRejoinRequest::getGroupId, groupId).eq(GroupRejoinRequest::getStatus, "PENDING")
            .orderByAsc(GroupRejoinRequest::getId));
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public GroupWorkloadResponse candidates(Long operatorId, Long groupId, Long formerUserId) {
        access.lockActiveGroup(groupId);
        access.ensureManager(access.requireMember(operatorId, groupId));
        requireFormerMember(formerUserId, groupId);
        return workload.find(groupId, formerUserId);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void approve(Long operatorId, Long groupId, Long requestId, GroupRecoveryRequest selection) {
        access.lockActiveGroup(groupId);
        access.ensureManager(access.requireMember(operatorId, groupId));
        GroupRejoinRequest request = findPending(groupId, requestId);
        activateFormerMember(request.getUserId(), groupId, selection);
        request.setStatus("APPROVED");
        request.setHandledBy(operatorId);
        request.setHandledAt(LocalDateTime.now());
        requireChanged(requests.updateById(request));
        notifications.send(request.getUserId(), groupId, "REJOIN_APPROVED", requestId,
            "重新加入申请已批准，负责人分配已同步处理", java.util.Map.of("requestId", requestId));
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void reject(Long operatorId, Long groupId, Long requestId) {
        access.lockActiveGroup(groupId);
        access.ensureManager(access.requireMember(operatorId, groupId));
        GroupRejoinRequest request = findPending(groupId, requestId);
        request.setStatus("REJECTED");
        request.setHandledBy(operatorId);
        request.setHandledAt(LocalDateTime.now());
        requireChanged(requests.updateById(request));
        notifications.send(request.getUserId(), groupId, "REJOIN_REJECTED", requestId,
            "重新加入申请被拒绝", java.util.Map.of("requestId", requestId));
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void activateFormerMember(Long userId, Long groupId, GroupRecoveryRequest selection) {
        TaskGroup group = access.lockActiveGroup(groupId);
        TaskGroupMember member = requireFormerMember(userId, groupId);
        GroupWorkloadResponse current = workload.find(groupId, userId);
        workload.applyRecovery(current, selection);
        requireChanged(members.update(null, new LambdaUpdateWrapper<TaskGroupMember>()
            .eq(TaskGroupMember::getId, member.getId()).eq(TaskGroupMember::getStatus, member.getStatus())
            .set(TaskGroupMember::getStatus, "ACTIVE").set(TaskGroupMember::getRole, "MEMBER")
            .set(TaskGroupMember::getJoinedAt, LocalDateTime.now()).set(TaskGroupMember::getLeftAt, null)
            .set(TaskGroupMember::getMembershipVersion, member.getMembershipVersion() + 1)));
        List<GroupAssignmentChange> restored = new java.util.ArrayList<>();
        for (var task : current.tasks()) {
            if (selection.restoreTaskIds().contains(task.id())) {
                restored.add(new GroupAssignmentChange("TASK", task.id(), task.id(), task.title(),
                    task.title(), userId, userId, true));
            }
        }
        for (var step : current.steps()) {
            if (selection.restoreStepIds().contains(step.id())) {
                restored.add(new GroupAssignmentChange("STEP", step.id(), step.taskId(), step.taskTitle(),
                    step.title(), userId, userId, true));
            }
        }
        notifications.notifyAssignmentChanges(group, restored);
        requests.update(null, new LambdaUpdateWrapper<GroupRejoinRequest>()
            .eq(GroupRejoinRequest::getGroupId, groupId).eq(GroupRejoinRequest::getUserId, userId)
            .eq(GroupRejoinRequest::getStatus, "PENDING").set(GroupRejoinRequest::getStatus, "CANCELLED")
            .set(GroupRejoinRequest::getHandledAt, LocalDateTime.now()));
        invitations.update(null, new LambdaUpdateWrapper<TaskGroupInvitation>()
            .eq(TaskGroupInvitation::getGroupId, groupId).eq(TaskGroupInvitation::getInviteeId, userId)
            .eq(TaskGroupInvitation::getStatus, "PENDING").set(TaskGroupInvitation::getStatus, "CANCELLED")
            .set(TaskGroupInvitation::getHandledAt, LocalDateTime.now()));
    }

    private TaskGroupMember requireFormerMember(Long userId, Long groupId) {
        TaskGroupMember member = access.findMembership(userId, groupId);
        if (member == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "你没有该工作组的历史成员关系");
        }
        if ("ACTIVE".equals(member.getStatus())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "用户已是当前成员");
        }
        return member;
    }

    private GroupRejoinRequest findPending(Long groupId, Long requestId) {
        GroupRejoinRequest request = requests.selectOne(new LambdaQueryWrapper<GroupRejoinRequest>()
            .eq(GroupRejoinRequest::getId, requestId).eq(GroupRejoinRequest::getGroupId, groupId));
        if (request == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "申请不存在");
        }
        if (!"PENDING".equals(request.getStatus())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "申请已处理");
        }
        return request;
    }

    private void requireChanged(int rows) {
        if (rows != 1) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "成员申请已变化，请刷新后重试");
        }
    }
}
