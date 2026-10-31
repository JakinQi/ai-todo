package com.qijx.aitodo.group.service;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.web.server.ResponseStatusException;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.qijx.aitodo.group.entity.*;
import com.qijx.aitodo.group.mapper.*;

@Service
public class GroupLifecycleService {
    private final GroupAccessService access;
    private final TaskGroupMapper groups;
    private final TaskGroupMemberMapper members;
    private final GroupOwnershipTransferMapper transfers;
    private final GroupRejoinRequestMapper rejoins;
    private final TaskGroupInvitationMapper invitations;
    private final GroupNotificationService notifications;

    public GroupLifecycleService(GroupAccessService access, TaskGroupMapper groups,
            TaskGroupMemberMapper members, GroupOwnershipTransferMapper transfers,
            GroupRejoinRequestMapper rejoins, TaskGroupInvitationMapper invitations,
            GroupNotificationService notifications) {
        this.access = access;
        this.groups = groups;
        this.members = members;
        this.transfers = transfers;
        this.rejoins = rejoins;
        this.invitations = invitations;
        this.notifications = notifications;
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public GroupOwnershipTransfer proposeTransfer(Long userId, Long groupId, Long recipientId) {
        TaskGroup group = access.lockActiveGroup(groupId);
        access.ensureOwner(group, access.requireMember(userId, groupId));
        if (userId.equals(recipientId)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "不能向自己转让所有权");
        }
        TaskGroupMember recipient = access.requireMember(recipientId, groupId);
        if (transfers.selectCount(new LambdaQueryWrapper<GroupOwnershipTransfer>()
            .eq(GroupOwnershipTransfer::getGroupId, groupId)
            .eq(GroupOwnershipTransfer::getStatus, "PENDING")) > 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "当前已有待处理转让");
        }
        GroupOwnershipTransfer transfer = new GroupOwnershipTransfer();
        transfer.setGroupId(groupId);
        transfer.setFromUserId(userId);
        transfer.setToUserId(recipientId);
        transfer.setToMembershipVersion(recipient.getMembershipVersion());
        transfer.setStatus("PENDING");
        transfer.setCreatedAt(LocalDateTime.now());
        requireChanged(transfers.insert(transfer));
        notifications.send(recipientId, groupId, "OWNERSHIP_TRANSFER", transfer.getId(),
            "收到工作组所有权转让，请接受或拒绝", Map.of("transferId", transfer.getId()));
        return transfer;
    }

    public List<GroupOwnershipTransfer> listMyTransfers(Long userId) {
        return transfers.selectList(new LambdaQueryWrapper<GroupOwnershipTransfer>()
            .and(query -> query.eq(GroupOwnershipTransfer::getToUserId, userId)
                .or().eq(GroupOwnershipTransfer::getFromUserId, userId))
            .orderByDesc(GroupOwnershipTransfer::getId).last("LIMIT 100"));
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void acceptTransfer(Long userId, Long transferId) {
        GroupOwnershipTransfer transfer = findTransfer(transferId, userId);
        TaskGroup group = access.lockActiveGroup(transfer.getGroupId());
        transfer = findTransfer(transferId, userId);
        ensurePending(transfer);
        TaskGroupMember recipient = access.requireMember(userId, group.getId());
        if (!recipient.getMembershipVersion().equals(transfer.getToMembershipVersion())
            || !group.getOwnerId().equals(transfer.getFromUserId())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "转让参与者或成员关系已变化");
        }
        TaskGroupMember owner = access.requireMember(transfer.getFromUserId(), group.getId());
        access.ensureOwner(group, owner);
        if (groups.selectCount(new LambdaQueryWrapper<TaskGroup>()
            .eq(TaskGroup::getOwnerId, userId).eq(TaskGroup::getName, group.getName())
            .ne(TaskGroup::getId, group.getId())) > 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "接收方已有同名工作组，暂不能转让");
        }
        owner.setRole("MEMBER");
        recipient.setRole("OWNER");
        requireChanged(members.updateById(owner));
        requireChanged(members.updateById(recipient));
        group.setOwnerId(userId);
        group.setUpdatedAt(LocalDateTime.now());
        try {
            requireChanged(groups.updateById(group));
        } catch (DataIntegrityViolationException exception) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "接收方已有同名工作组，请刷新后重试", exception);
        }
        finishTransfer(transfer, "ACCEPTED");
        notifications.send(transfer.getFromUserId(), group.getId(), "TRANSFER_ACCEPTED", transferId,
            "所有权转让成功，你已变为 MEMBER 并继续留在工作组", Map.of("ownerId", userId));
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void rejectTransfer(Long userId, Long transferId) {
        GroupOwnershipTransfer transfer = findTransfer(transferId, userId);
        access.lockActiveGroup(transfer.getGroupId());
        transfer = findTransfer(transferId, userId);
        ensurePending(transfer);
        access.requireMember(userId, transfer.getGroupId());
        finishTransfer(transfer, "REJECTED");
        notifications.send(transfer.getFromUserId(), transfer.getGroupId(), "TRANSFER_REJECTED", transferId,
            "所有权转让已被拒绝", Map.of("transferId", transferId));
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void archive(Long userId, Long groupId) {
        TaskGroup group = access.lockActiveGroup(groupId);
        access.ensureOwner(group, access.requireMember(userId, groupId));
        LocalDateTime now = LocalDateTime.now();
        group.setStatus("ARCHIVED");
        group.setArchivedAt(now);
        group.setUpdatedAt(now);
        requireChanged(groups.updateById(group));
        // ACTIVE memberships are frozen as the archive's access-control snapshot.
        List<TaskGroupMember> archiveMembers = members.selectList(new LambdaQueryWrapper<TaskGroupMember>()
            .eq(TaskGroupMember::getGroupId, groupId).eq(TaskGroupMember::getStatus, "ACTIVE"));
        for (TaskGroupMember member : archiveMembers) {
            notifications.send(member.getUserId(), groupId, "GROUP_ARCHIVED", groupId,
                "工作组已解散，历史资料可只读查看：" + group.getName(), Map.of("groupId", groupId));
        }
        invitations.update(null, new LambdaUpdateWrapper<TaskGroupInvitation>()
            .eq(TaskGroupInvitation::getGroupId, groupId).eq(TaskGroupInvitation::getStatus, "PENDING")
            .set(TaskGroupInvitation::getStatus, "CANCELLED").set(TaskGroupInvitation::getHandledAt, now));
        List<GroupRejoinRequest> pendingRejoins = rejoins.selectList(new LambdaQueryWrapper<GroupRejoinRequest>()
            .eq(GroupRejoinRequest::getGroupId, groupId).eq(GroupRejoinRequest::getStatus, "PENDING"));
        for (GroupRejoinRequest request : pendingRejoins) {
            request.setStatus("CANCELLED");
            request.setHandledAt(now);
            requireChanged(rejoins.updateById(request));
            notifications.send(request.getUserId(), groupId, "REJOIN_CANCELLED", request.getId(),
                "工作组已解散，重新加入申请已取消", Map.of("requestId", request.getId()));
        }
        List<GroupOwnershipTransfer> pendingTransfers = transfers.selectList(
            new LambdaQueryWrapper<GroupOwnershipTransfer>()
                .eq(GroupOwnershipTransfer::getGroupId, groupId).eq(GroupOwnershipTransfer::getStatus, "PENDING"));
        for (GroupOwnershipTransfer transfer : pendingTransfers) {
            finishTransfer(transfer, "CANCELLED");
        }
    }

    private GroupOwnershipTransfer findTransfer(Long transferId, Long recipientId) {
        GroupOwnershipTransfer transfer = transfers.selectOne(new LambdaQueryWrapper<GroupOwnershipTransfer>()
            .eq(GroupOwnershipTransfer::getId, transferId).eq(GroupOwnershipTransfer::getToUserId, recipientId));
        if (transfer == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "转让申请不存在");
        }
        return transfer;
    }

    private void ensurePending(GroupOwnershipTransfer transfer) {
        if (!"PENDING".equals(transfer.getStatus())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "转让申请已处理");
        }
    }

    private void finishTransfer(GroupOwnershipTransfer transfer, String status) {
        transfer.setStatus(status);
        transfer.setHandledAt(LocalDateTime.now());
        requireChanged(transfers.updateById(transfer));
    }

    private void requireChanged(int rows) {
        if (rows != 1) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "工作组状态已变化，请刷新后重试");
        }
    }
}
