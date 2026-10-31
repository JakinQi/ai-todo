package com.qijx.aitodo.group.service;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.qijx.aitodo.group.entity.*;
import com.qijx.aitodo.group.mapper.*;

@Service
public class GroupAccessService {
    private final TaskGroupMapper groups;
    private final TaskGroupMemberMapper members;

    public GroupAccessService(TaskGroupMapper groups, TaskGroupMemberMapper members) {
        this.groups = groups;
        this.members = members;
    }

    public TaskGroup findGroup(Long groupId) {
        TaskGroup group = groups.selectById(groupId);
        if (group == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "工作组不存在");
        }
        return group;
    }

    // Every group mutation holds this row lock until its transaction commits.
    public TaskGroup lockActiveGroup(Long groupId) {
        TaskGroup group = groups.lockById(groupId);
        if (group == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "工作组不存在");
        }
        ensureActive(group);
        return group;
    }

    public void ensureActive(TaskGroup group) {
        if (!"ACTIVE".equals(group.getStatus())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "工作组已解散，仅允许只读访问");
        }
    }

    public TaskGroupMember findMembership(Long userId, Long groupId) {
        return members.selectOne(new LambdaQueryWrapper<TaskGroupMember>()
            .eq(TaskGroupMember::getGroupId, groupId).eq(TaskGroupMember::getUserId, userId));
    }

    public TaskGroupMember requireMember(Long userId, Long groupId) {
        TaskGroupMember member = findMembership(userId, groupId);
        if (member == null || !"ACTIVE".equals(member.getStatus())) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "工作组不存在或你不是当前成员");
        }
        return member;
    }

    public TaskGroupMember requireReadable(Long userId, Long groupId) {
        findGroup(groupId);
        return requireMember(userId, groupId);
    }

    public void ensureManager(TaskGroupMember member) {
        if (!"OWNER".equals(member.getRole()) && !"ADMIN".equals(member.getRole())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "仅 OWNER 或 ADMIN 可以执行该操作");
        }
    }

    public void ensureOwner(TaskGroup group, TaskGroupMember member) {
        if (!"OWNER".equals(member.getRole()) || !group.getOwnerId().equals(member.getUserId())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "仅 OWNER 可以执行该操作");
        }
    }

    public void validateAssignee(Long groupId, Long assigneeId) {
        if (assigneeId == null) {
            return;
        }
        TaskGroupMember member = findMembership(assigneeId, groupId);
        if (member == null || !"ACTIVE".equals(member.getStatus())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "负责人必须是当前小组成员");
        }
    }
}
