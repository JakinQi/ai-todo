package com.qijx.aitodo.group.service;

import java.time.LocalDateTime;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.web.server.ResponseStatusException;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.qijx.aitodo.group.dto.*;
import com.qijx.aitodo.group.entity.*;
import com.qijx.aitodo.group.mapper.*;
import com.qijx.aitodo.user.entity.User;
import com.qijx.aitodo.user.mapper.UserMapper;

@Service
public class GroupInvitationService {
    private final TaskGroupMemberMapper members;
    private final TaskGroupInvitationMapper invitations;
    private final TaskGroupMapper groups;
    private final UserMapper users;
    private final GroupAccessService access;
    private final GroupWorkloadService workload;
    private final GroupRejoinService rejoin;
    private final GroupNotificationService notifications;
    private final ObjectMapper json = new ObjectMapper();

    public GroupInvitationService(TaskGroupMemberMapper members, TaskGroupInvitationMapper invitations,
            TaskGroupMapper groups, UserMapper users, GroupAccessService access, GroupWorkloadService workload,
            GroupRejoinService rejoin, GroupNotificationService notifications) {
        this.members = members;
        this.invitations = invitations;
        this.groups = groups;
        this.users = users;
        this.access = access;
        this.workload = workload;
        this.rejoin = rejoin;
        this.notifications = notifications;
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public InvitationResponse createInvitation(Long inviterId, Long groupId, InvitationCreateRequest request) {
        TaskGroup group = access.lockActiveGroup(groupId);
        access.ensureManager(access.requireMember(inviterId, groupId));
        String account = request.getAccount().trim();
        User invitee = users.selectOne(new LambdaQueryWrapper<User>()
            .and(query -> query.eq(User::getUsername, account).or().eq(User::getEmail, account)));
        if (invitee == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "被邀请用户不存在");
        }
        if (!"ACTIVE".equals(invitee.getStatus()) || invitee.getId().equals(inviterId)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "不能邀请自己或被禁用的用户");
        }
        TaskGroupMember former = access.findMembership(invitee.getId(), groupId);
        if (former != null && "ACTIVE".equals(former.getStatus())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "被邀请用户已是当前成员");
        }
        if (invitations.selectCount(new LambdaQueryWrapper<TaskGroupInvitation>()
            .eq(TaskGroupInvitation::getGroupId, groupId).eq(TaskGroupInvitation::getInviteeId, invitee.getId())
            .eq(TaskGroupInvitation::getStatus, "PENDING")) > 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "已有待处理邀请");
        }
        TaskGroupInvitation invitation = new TaskGroupInvitation();
        if (former != null) {
            GroupRecoveryRequest selection = new GroupRecoveryRequest(request.getRecoverySnapshot(),
                request.getRestoreTaskIds(), request.getRestoreStepIds());
            workload.validateSelection(workload.find(groupId, invitee.getId()), selection);
            invitation.setRecoverySnapshot(selection.snapshot());
            invitation.setInviteeMembershipVersion(former.getMembershipVersion());
            try {
                invitation.setRecoveryTaskIds(json.writeValueAsString(selection.restoreTaskIds()));
                invitation.setRecoveryStepIds(json.writeValueAsString(selection.restoreStepIds()));
            } catch (JsonProcessingException exception) {
                throw new IllegalStateException(exception);
            }
        }
        invitation.setGroupId(groupId);
        invitation.setInviterId(inviterId);
        invitation.setInviteeId(invitee.getId());
        invitation.setStatus("PENDING");
        invitation.setCreatedAt(LocalDateTime.now());
        requireChanged(invitations.insert(invitation));
        notifications.send(invitee.getId(), groupId, "GROUP_INVITATION", invitation.getId(),
            "收到工作组邀请：" + group.getName(), java.util.Map.of("invitationId", invitation.getId()));
        InvitationResponse response = new InvitationResponse();
        response.setId(invitation.getId());
        response.setGroupId(groupId);
        response.setGroupName(group.getName());
        response.setInviterId(inviterId);
        response.setInviterName(users.selectById(inviterId).getUsername());
        response.setInviteeId(invitee.getId());
        response.setInviteeName(invitee.getUsername());
        response.setStatus("PENDING");
        response.setCreatedAt(invitation.getCreatedAt());
        return response;
    }

    public List<InvitationResponse> listPendingInvitations(Long inviteeId) {
        return invitations.selectPendingInvitationResponse(inviteeId);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void cancelInvitation(Long operatorId, Long groupId, Long invitationId) {
        access.lockActiveGroup(groupId);
        access.ensureManager(access.requireMember(operatorId, groupId));
        TaskGroupInvitation invitation = invitations.selectOne(new LambdaQueryWrapper<TaskGroupInvitation>()
            .eq(TaskGroupInvitation::getId, invitationId).eq(TaskGroupInvitation::getGroupId, groupId));
        if (invitation == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "邀请不存在");
        }
        requirePending(invitation);
        invitation.setStatus("CANCELLED");
        invitation.setHandledAt(LocalDateTime.now());
        requireChanged(invitations.updateById(invitation));
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public GroupResponse acceptInvitation(Long userId, Long invitationId) {
        TaskGroupInvitation invitation = ownedInvitation(userId, invitationId);
        access.lockActiveGroup(invitation.getGroupId());
        invitation = ownedInvitation(userId, invitationId);
        requirePending(invitation);
        access.ensureManager(access.requireMember(invitation.getInviterId(), invitation.getGroupId()));
        TaskGroupMember member = access.findMembership(userId, invitation.getGroupId());
        if (member != null) {
            if ("ACTIVE".equals(member.getStatus())) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "你已是当前成员");
            }
            if (!member.getMembershipVersion().equals(invitation.getInviteeMembershipVersion())) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "成员关系已变化，请重新邀请");
            }
            rejoin.activateFormerMember(userId, invitation.getGroupId(), readSelection(invitation));
        } else {
            member = new TaskGroupMember();
            member.setGroupId(invitation.getGroupId());
            member.setUserId(userId);
            member.setRole("MEMBER");
            member.setStatus("ACTIVE");
            member.setMembershipVersion(1L);
            member.setJoinedAt(LocalDateTime.now());
            requireChanged(members.insert(member));
        }
        invitation.setStatus("ACCEPTED");
        invitation.setHandledAt(LocalDateTime.now());
        requireChanged(invitations.updateById(invitation));
        notifications.send(invitation.getInviterId(), invitation.getGroupId(), "INVITATION_ACCEPTED", invitationId,
            "工作组邀请已被接受", java.util.Map.of("userId", userId));
        return groups.selectGroupResponseByIdAndMemberUserId(invitation.getGroupId(), userId);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void rejectInvitation(Long userId, Long invitationId) {
        TaskGroupInvitation invitation = ownedInvitation(userId, invitationId);
        access.lockActiveGroup(invitation.getGroupId());
        invitation = ownedInvitation(userId, invitationId);
        requirePending(invitation);
        invitation.setStatus("REJECTED");
        invitation.setHandledAt(LocalDateTime.now());
        requireChanged(invitations.updateById(invitation));
        notifications.send(invitation.getInviterId(), invitation.getGroupId(), "INVITATION_REJECTED", invitationId,
            "工作组邀请已被拒绝", java.util.Map.of("userId", userId));
    }

    private GroupRecoveryRequest readSelection(TaskGroupInvitation invitation) {
        try {
            if (invitation.getRecoverySnapshot() == null) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "历史成员邀请需重新确认恢复项");
            }
            List<Long> taskIds = json.readValue(invitation.getRecoveryTaskIds(), new TypeReference<List<Long>>() {});
            List<Long> stepIds = json.readValue(invitation.getRecoveryStepIds(), new TypeReference<List<Long>>() {});
            return new GroupRecoveryRequest(invitation.getRecoverySnapshot(), taskIds, stepIds);
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("读取邀请恢复项失败", exception);
        }
    }

    private TaskGroupInvitation ownedInvitation(Long userId, Long invitationId) {
        TaskGroupInvitation invitation = invitations.selectOne(new LambdaQueryWrapper<TaskGroupInvitation>()
            .eq(TaskGroupInvitation::getId, invitationId).eq(TaskGroupInvitation::getInviteeId, userId));
        if (invitation == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "邀请不存在");
        }
        return invitation;
    }

    private void requirePending(TaskGroupInvitation invitation) {
        if (!"PENDING".equals(invitation.getStatus())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "邀请已处理");
        }
    }

    private void requireChanged(int rows) {
        if (rows != 1) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "邀请状态已变化");
        }
    }
}
