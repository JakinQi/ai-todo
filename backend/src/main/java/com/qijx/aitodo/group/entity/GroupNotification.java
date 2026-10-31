package com.qijx.aitodo.group.entity;

import java.time.LocalDateTime;
import com.baomidou.mybatisplus.annotation.*;
import lombok.Data;

@Data
@TableName("group_notifications")
public class GroupNotification {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long userId;
    private Long groupId;
    private String type;
    private Long resourceId;
    private String message;
    private String payload;
    private LocalDateTime readAt;
    private LocalDateTime createdAt;
}
