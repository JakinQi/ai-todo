package com.qijx.aitodo.group.service;

import java.time.LocalDateTime;
import java.nio.charset.StandardCharsets;
import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.qijx.aitodo.group.entity.*;
import com.qijx.aitodo.group.mapper.*;
import com.qijx.aitodo.group.dto.GroupAssignmentChange;
import com.qijx.aitodo.user.entity.User;
import com.qijx.aitodo.user.mapper.UserMapper;

@Service
public class GroupNotificationService {
    private final GroupNotificationMapper notifications;
    private final TaskGroupMemberMapper members;
    private final UserMapper users;
    private final ObjectMapper json = new ObjectMapper().findAndRegisterModules();

    public GroupNotificationService(GroupNotificationMapper notifications, TaskGroupMemberMapper members,
            UserMapper users) {
        this.notifications = notifications;
        this.members = members;
        this.users = users;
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

    // Callers hold the group lock; assignment updates and notifications commit together.
    public void notifyAssignmentChanges(TaskGroup group, List<GroupAssignmentChange> changes) {
        if (!"ACTIVE".equals(group.getStatus()) || changes.isEmpty()) {
            return;
        }
        Map<Long, List<Map<String, Object>>> inboxes = new LinkedHashMap<>();
        Map<Long, Boolean> activeMembers = new HashMap<>();
        Map<Long, String> userNames = new HashMap<>();
        for (GroupAssignmentChange change : changes) {
            if (!change.restored() && Objects.equals(change.previousAssigneeId(), change.assigneeId())) {
                continue;
            }
            if (change.restored()) {
                addAssignmentNotice(inboxes, activeMembers, userNames, group.getId(),
                    change.assigneeId(), change, "RESTORED");
            } else {
                String previousChange = "TRANSFERRED";
                if (change.assigneeId() == null) {
                    previousChange = "UNASSIGNED";
                }
                addAssignmentNotice(inboxes, activeMembers, userNames, group.getId(),
                    change.previousAssigneeId(), change, previousChange);
                addAssignmentNotice(inboxes, activeMembers, userNames, group.getId(),
                    change.assigneeId(), change, "ASSIGNED");
            }
        }
        for (var inbox : inboxes.entrySet()) {
            sendAssignmentSummary(inbox.getKey(), group, inbox.getValue());
        }
    }

    private void addAssignmentNotice(Map<Long, List<Map<String, Object>>> inboxes,
            Map<Long, Boolean> activeMembers, Map<Long, String> userNames, Long groupId,
            Long recipientId, GroupAssignmentChange change, String action) {
        if (recipientId == null) {
            return;
        }
        boolean active = activeMembers.computeIfAbsent(recipientId, id ->
            members.selectCount(new LambdaQueryWrapper<TaskGroupMember>()
                .eq(TaskGroupMember::getGroupId, groupId).eq(TaskGroupMember::getUserId, id)
                .eq(TaskGroupMember::getStatus, "ACTIVE")) > 0);
        if (!active) {
            return;
        }
        Map<String, Object> item = new LinkedHashMap<>();
        item.put("kind", change.kind());
        item.put("id", change.id());
        item.put("taskId", change.taskId());
        item.put("taskTitle", change.taskTitle());
        item.put("title", change.title());
        item.put("previousAssigneeId", change.previousAssigneeId());
        item.put("previousAssigneeName", assignmentUserName(change.previousAssigneeId(), userNames));
        item.put("assigneeId", change.assigneeId());
        item.put("assigneeName", assignmentUserName(change.assigneeId(), userNames));
        item.put("change", action);
        inboxes.computeIfAbsent(recipientId, id -> new ArrayList<>()).add(item);
    }

    private String assignmentUserName(Long userId, Map<Long, String> userNames) {
        if (userId == null) {
            return null;
        }
        return userNames.computeIfAbsent(userId, id -> {
            User user = users.selectById(id);
            if (user == null) {
                return "用户 #" + id;
            }
            return user.getUsername();
        });
    }

    private void sendAssignmentSummary(Long userId, TaskGroup group, List<Map<String, Object>> items) {
        List<Map<String, Object>> chunk = new ArrayList<>();
        for (var item : items) {
            chunk.add(item);
            // MySQL TEXT is limited to 65535 bytes; split only oversized summaries.
            try {
                int bytes = json.writeValueAsString(Map.of("groupName", group.getName(), "items", chunk))
                    .getBytes(StandardCharsets.UTF_8).length;
                if (bytes > 60000 && chunk.size() > 1) {
                    chunk.remove(chunk.size() - 1);
                    sendAssignmentChunk(userId, group, chunk);
                    chunk = new ArrayList<>();
                    chunk.add(item);
                }
            } catch (JsonProcessingException exception) {
                throw new IllegalStateException("通知内容序列化失败", exception);
            }
        }
        if (!chunk.isEmpty()) {
            sendAssignmentChunk(userId, group, chunk);
        }
    }

    private void sendAssignmentChunk(Long userId, TaskGroup group, List<Map<String, Object>> items) {
        String type = "ASSIGNMENTS_CHANGED";
        String message = "工作组「" + group.getName() + "」：" + items.size() + " 项任务或步骤的分配已更新";
        if (items.stream().allMatch(item -> "RESTORED".equals(item.get("change")))) {
            type = "ASSIGNMENTS_RESTORED";
            message = "工作组「" + group.getName() + "」：已恢复你负责的 " + items.size() + " 项任务或步骤";
        } else if (items.size() == 1) {
            type = "ASSIGNMENT_CHANGED";
            Map<String, Object> item = items.get(0);
            String label = "任务";
            if ("STEP".equals(item.get("kind"))) {
                label = "步骤";
            }
            String detail = "已分配给你";
            if ("TRANSFERRED".equals(item.get("change"))) {
                detail = "已转交给「" + item.get("assigneeName") + "」";
            } else if ("UNASSIGNED".equals(item.get("change"))) {
                detail = "已解除你的负责人分配";
            }
            message = "工作组「" + group.getName() + "」：" + label + "「" + item.get("title") + "」" + detail;
        }
        Long taskId = (Long) items.get(0).get("taskId");
        send(userId, group.getId(), type, taskId, message, Map.of("groupName", group.getName(), "items", items));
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
