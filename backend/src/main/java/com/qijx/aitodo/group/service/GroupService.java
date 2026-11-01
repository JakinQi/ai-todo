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
import com.qijx.aitodo.group.dto.GroupWorkloadResponse;
import com.qijx.aitodo.group.dto.GroupFormerResponse;
import com.qijx.aitodo.group.dto.GroupUpdateRequest;
import org.springframework.dao.DataIntegrityViolationException;
import com.qijx.aitodo.group.dto.GroupCreateRequest;
import com.qijx.aitodo.group.dto.GroupMemberResponse;
import com.qijx.aitodo.group.dto.GroupMemberRoleUpdateRequest;
import com.qijx.aitodo.group.dto.GroupResponse;
import com.qijx.aitodo.group.entity.TaskGroup;
import com.qijx.aitodo.group.entity.TaskGroupMember;
import com.qijx.aitodo.group.mapper.TaskGroupMapper;
import com.qijx.aitodo.group.mapper.TaskGroupMemberMapper;
import com.qijx.aitodo.group.mapper.GroupOwnershipTransferMapper;
import com.qijx.aitodo.group.entity.GroupOwnershipTransfer;
import com.qijx.aitodo.user.mapper.UserMapper;

@Service
public class GroupService {
    private final TaskGroupMapper taskGroupMapper;
    private final TaskGroupMemberMapper taskGroupMemberMapper;
    private final UserMapper userMapper;
    private final GroupAccessService access;
    private final GroupWorkloadService workload;
    private final GroupNotificationService notifications;
    private final GroupOwnershipTransferMapper transfers;

    public GroupService(TaskGroupMapper taskGroupMapper, TaskGroupMemberMapper taskGroupMemberMapper,
                        UserMapper userMapper, GroupAccessService access, GroupWorkloadService workload,
                        GroupNotificationService notifications, GroupOwnershipTransferMapper transfers){
        this.taskGroupMapper = taskGroupMapper;
        this.taskGroupMemberMapper = taskGroupMemberMapper;
        this.userMapper = userMapper;
        this.access = access;
        this.workload = workload;
        this.notifications = notifications;
        this.transfers = transfers;
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public GroupResponse createGroup(Long userId, GroupCreateRequest request){
        String groupName = request.getName().trim();

        Long duplicateCount = taskGroupMapper.selectCount(
            new LambdaQueryWrapper<TaskGroup>()
                .eq(TaskGroup::getOwnerId, userId)
                .eq(TaskGroup::getName, groupName)    
        );

        if(duplicateCount > 0){
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "你已创建过同名工作组");
        }

        LocalDateTime now = LocalDateTime.now();

        TaskGroup taskGroup = new TaskGroup();

        taskGroup.setName(groupName);
        taskGroup.setDescription(request.getDescription());
        taskGroup.setOwnerId(userId);
        taskGroup.setCreatorId(userId);
        taskGroup.setStatus("ACTIVE");
        taskGroup.setCreatedAt(now);
        taskGroup.setUpdatedAt(now);

        int insertedGroups = taskGroupMapper.insert(taskGroup);

        if(insertedGroups != 1){
            throw new IllegalStateException("创建小组失败");
        }

        TaskGroupMember ownerMember = new TaskGroupMember();

        ownerMember.setGroupId(taskGroup.getId());
        ownerMember.setUserId(userId);
        ownerMember.setRole("OWNER");
        ownerMember.setStatus("ACTIVE");
        ownerMember.setMembershipVersion(1L);
        ownerMember.setJoinedAt(now);

        int insertedGroupMembers = taskGroupMemberMapper.insert(ownerMember);

        if(insertedGroupMembers != 1){
            throw new IllegalStateException("创建小组负责人失败");
        }

        return toGroupResponse(taskGroup, "OWNER");
    }

    public List<GroupResponse> listMyGroups(Long userId){
        return taskGroupMapper.selectGroupsByMemberUserId(userId);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public GroupResponse updateGroup(Long userId, Long groupId, GroupUpdateRequest request) {
        TaskGroup group = access.lockActiveGroup(groupId);
        TaskGroupMember member = access.requireMember(userId, groupId);
        access.ensureManager(member);
        if (request.name() == null && request.description() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "请提供名称或描述");
        }
        if (request.name() != null) {
            if (request.name().isBlank()) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "工作组名称不能为空");
            }
            group.setName(request.name().trim());
        }
        if (request.description() != null) {
            group.setDescription(request.description().trim());
        }
        group.setUpdatedAt(LocalDateTime.now());
        try {
            if (taskGroupMapper.updateById(group) != 1) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "工作组已变化，请刷新后重试");
            }
        } catch (DataIntegrityViolationException exception) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "该负责人已有同名工作组", exception);
        }
        return toGroupResponse(group, member.getRole());
    }

    public List<GroupResponse> listArchivedGroups(Long userId) {
        return taskGroupMapper.selectArchivedGroups(userId);
    }

    public List<GroupFormerResponse> listFormerGroups(Long userId) {
        return taskGroupMapper.selectFormerGroups(userId);
    }

    public GroupResponse getGroupDetail(Long userId, Long groupId){
        TaskGroupMember membership = access.requireReadable(userId, groupId);

        TaskGroup group = taskGroupMapper.selectById(groupId);

        if(group == null){
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "小组不存在");
        }

        return toGroupResponse(group, membership.getRole());
    }

    public List<GroupMemberResponse> listGroupMembers(Long userId, Long groupId){
        access.requireReadable(userId, groupId);

        return taskGroupMemberMapper.selectGroupMembers(groupId);
    }

    public GroupWorkloadResponse previewDeparture(Long operatorId, Long groupId, Long memberUserId) {
        TaskGroup group = access.findGroup(groupId);
        access.ensureActive(group);
        TaskGroupMember operator = access.requireMember(operatorId, groupId);
        TaskGroupMember target = access.requireMember(memberUserId, groupId);
        ensureCanDepart(group, operator, target);
        return workload.find(groupId, memberUserId);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void leaveGroup(Long userId, Long groupId) {
        depart(userId, groupId, userId);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void removeMember(Long operatorId, Long groupId, Long memberUserId) {
        if (operatorId.equals(memberUserId)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "请使用主动退出接口");
        }
        depart(operatorId, groupId, memberUserId);
    }

    private void depart(Long operatorId, Long groupId, Long memberUserId) {
        TaskGroup group = access.lockActiveGroup(groupId);
        TaskGroupMember operator = access.requireMember(operatorId, groupId);
        TaskGroupMember target = access.requireMember(memberUserId, groupId);
        ensureCanDepart(group, operator, target);
        GroupWorkloadResponse unfinished = workload.find(groupId, memberUserId);
        String state = "REMOVED";
        if (operatorId.equals(memberUserId)) {
            state = "LEFT";
        }
        int changed = taskGroupMemberMapper.update(null, new LambdaUpdateWrapper<TaskGroupMember>()
            .eq(TaskGroupMember::getId, target.getId()).eq(TaskGroupMember::getStatus, "ACTIVE")
            .set(TaskGroupMember::getStatus, state).set(TaskGroupMember::getLeftAt, LocalDateTime.now())
            .set(TaskGroupMember::getMembershipVersion, target.getMembershipVersion() + 1));
        if (changed != 1) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "成员关系已变化");
        }
        List<GroupOwnershipTransfer> pendingTransfers = transfers.selectList(
            new LambdaQueryWrapper<GroupOwnershipTransfer>()
                .eq(GroupOwnershipTransfer::getGroupId, groupId)
                .eq(GroupOwnershipTransfer::getToUserId, memberUserId)
                .eq(GroupOwnershipTransfer::getStatus, "PENDING"));
        for (GroupOwnershipTransfer transfer : pendingTransfers) {
            transfer.setStatus("CANCELLED");
            transfer.setHandledAt(LocalDateTime.now());
            if (transfers.updateById(transfer) != 1) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "转让申请已变化");
            }
            notifications.send(transfer.getFromUserId(), groupId, "TRANSFER_CANCELLED", transfer.getId(),
                "接收人已离开工作组，所有权转让已取消", java.util.Map.of("transferId", transfer.getId()));
        }
        String name = userMapper.selectById(memberUserId).getUsername();
        notifications.notifyManagers(groupId, operatorId, "MEMBER_DEPARTED", memberUserId,
            name + " 已离开工作组，未完成事项保留原负责人", unfinished);
        if (!operatorId.equals(memberUserId)) {
            notifications.send(memberUserId, groupId, "MEMBER_REMOVED", memberUserId,
                "你已被移出工作组 " + group.getName(), java.util.Map.of("groupName", group.getName()));
        }
    }

    private void ensureCanDepart(TaskGroup group, TaskGroupMember operator, TaskGroupMember target) {
        if ("OWNER".equals(target.getRole()) || group.getOwnerId().equals(target.getUserId())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "OWNER 需要先转让所有权或解散工作组");
        }
        if (operator.getUserId().equals(target.getUserId())) {
            return;
        }
        access.ensureManager(operator);
        if ("ADMIN".equals(operator.getRole()) && !"MEMBER".equals(target.getRole())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "ADMIN 只能移除 MEMBER");
        }
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public GroupMemberResponse updateMemberRole(Long operatorId, Long groupId, Long memberUserId, GroupMemberRoleUpdateRequest request){
        String role = request.getRole();

        //验证是否为ADMIN或MEMBER
        String normalizedRole = resolveAssignableRole(role);

        //确认组存在
        TaskGroup group = access.lockActiveGroup(groupId);

        //确认关系，这一步是找操作者的关系
        TaskGroupMember membership = findMembership(operatorId, groupId);

        //确认找到的关系里操作者是OWNER
        ensureOwner(group, membership);

        //这一步才找被修改role的成员关系
        TaskGroupMember targetMembership = findMembership(memberUserId, groupId);

        //不允许OWNER被修改
        if(memberUserId.equals(group.getOwnerId()) || "OWNER".equals(targetMembership.getRole())){
            throw new ResponseStatusException(HttpStatus.CONFLICT, "不能通过成员角色接口修改小组负责人");
        }

        //如果请求角色不变，直接不执行操作即可
        if(targetMembership.getRole().equals(normalizedRole)){
            return toGroupMemberResponse(targetMembership);
        }

        //正式更新成员角色

        targetMembership.setRole(normalizedRole);
        int updatedRows = taskGroupMemberMapper.updateById(targetMembership);

        if(updatedRows != 1){
            throw new ResponseStatusException(HttpStatus.CONFLICT, "成员角色修改失败，成员关系可能已经变化");
        }

        return toGroupMemberResponse(targetMembership);
    }

    private TaskGroupMember findMembership(Long userId, Long groupId){
        return access.requireMember(userId, groupId);
    }

    private GroupResponse toGroupResponse(TaskGroup group, String role){
        GroupResponse response = new GroupResponse();

        response.setId(group.getId());
        response.setName(group.getName());
        response.setDescription(group.getDescription());
        response.setOwnerId(group.getOwnerId());
        response.setCreatorId(group.getCreatorId());
        response.setCurrentUserRole(role);
        response.setStatus(group.getStatus());
        response.setArchivedAt(group.getArchivedAt());
        response.setCreatedAt(group.getCreatedAt());
        response.setUpdatedAt(group.getUpdatedAt());

        return response;
    }

    private String resolveAssignableRole(String role){
        if(role == null){
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "角色不存在");
        }

        String normalizedRole = role.trim();

        if(!"ADMIN".equals(normalizedRole) && !"MEMBER".equals(normalizedRole)){
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "角色身份不正确");            
        }

        return normalizedRole;
    }

    private TaskGroup findGroup(Long groupId){
        TaskGroup group = taskGroupMapper.selectById(groupId);

        if(group == null){
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "工作组不存在");
        }

        return group;
    }

    private void ensureOwner(TaskGroup group, TaskGroupMember operatorMembership){
        if(!"OWNER".equals(operatorMembership.getRole()) || !group.getOwnerId().equals(operatorMembership.getUserId())){
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "只有小组负责人可以修改成员角色");
        }
    }

    private GroupMemberResponse toGroupMemberResponse(TaskGroupMember targetMembership){
        GroupMemberResponse response = new GroupMemberResponse();
        String username = userMapper.selectById(targetMembership.getUserId()).getUsername();

        response.setUserId(targetMembership.getUserId());
        response.setUsername(username);
        response.setRole(targetMembership.getRole());
        response.setJoinedAt(targetMembership.getJoinedAt());

        return response;
    }
}
