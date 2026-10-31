package com.qijx.aitodo.group.service;

import java.time.LocalDateTime;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.qijx.aitodo.group.entity.*;
import com.qijx.aitodo.group.mapper.*;

@Service
public class GroupNotificationService {
    private final GroupNotificationMapper notifications;
    private final TaskGroupMemberMapper members;
    private final ObjectMapper json = new ObjectMapper().findAndRegisterModules();

    public GroupNotificationService(GroupNotificationMapper notifications, TaskGroupMemberMapper members) {
        this.notifications = notifications;
        this.members = members;
    }

    public void send(Long userId, Long groupId, String type, Long resourceId, String message, Object payload) {
        GroupNotification notification = new GroupNotification();
        notification.setUserId(userId);
        notification.setGroupId(groupId);
        notification.setType(type);
        notification.setResourceId(resourceId);
        notification.setMessage(message);
        try {
            notification.setPayload(json.writeValueAsString(payload));
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("通知内容序列化失败", exception);
        }
        notification.setCreatedAt(LocalDateTime.now());
        if (notifications.insert(notification) != 1) {
            throw new IllegalStateException("通知保存失败");
        }
    }

    public void notifyManagers(Long groupId, Long excludedUserId, String type,
                               Long resourceId, String message, Object payload) {
        List<TaskGroupMember> managers = members.selectList(new LambdaQueryWrapper<TaskGroupMember>()
            .eq(TaskGroupMember::getGroupId, groupId).eq(TaskGroupMember::getStatus, "ACTIVE")
            .in(TaskGroupMember::getRole, "OWNER", "ADMIN"));
        for (TaskGroupMember manager : managers) {
            if (!manager.getUserId().equals(excludedUserId)) {
                send(manager.getUserId(), groupId, type, resourceId, message, payload);
            }
        }
    }

    public List<GroupNotification> list(Long userId, long beforeId) {
        List<GroupNotification> result = notifications.selectList(new LambdaQueryWrapper<GroupNotification>()
            .eq(GroupNotification::getUserId, userId)
            .lt(beforeId > 0, GroupNotification::getId, beforeId)
            .orderByDesc(GroupNotification::getId).last("LIMIT 50"));
        java.util.Map<Long, Boolean> readableGroups = new java.util.HashMap<>();
        for (GroupNotification notification : result) {
            boolean readable = readableGroups.computeIfAbsent(notification.getGroupId(), groupId ->
                members.selectCount(new LambdaQueryWrapper<TaskGroupMember>()
                    .eq(TaskGroupMember::getGroupId, groupId).eq(TaskGroupMember::getUserId, userId)
                    .eq(TaskGroupMember::getStatus, "ACTIVE")) > 0);
            if (!readable) {
                notification.setPayload("{}");
            }
        }
        return result;
    }

    public void markRead(Long userId, Long notificationId) {
        GroupNotification notification = notifications.selectOne(new LambdaQueryWrapper<GroupNotification>()
            .eq(GroupNotification::getId, notificationId).eq(GroupNotification::getUserId, userId));
        if (notification == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "通知不存在");
        }
        if (notification.getReadAt() == null) {
            notifications.update(null, new LambdaUpdateWrapper<GroupNotification>()
                .eq(GroupNotification::getId, notificationId).eq(GroupNotification::getUserId, userId)
                .isNull(GroupNotification::getReadAt).set(GroupNotification::getReadAt, LocalDateTime.now()));
        }
    }
}
