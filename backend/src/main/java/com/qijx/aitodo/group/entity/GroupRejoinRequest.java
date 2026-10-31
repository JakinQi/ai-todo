package com.qijx.aitodo.group.entity;

import java.time.LocalDateTime;
import com.baomidou.mybatisplus.annotation.*;
import lombok.Data;

@Data
@TableName("group_rejoin_requests")
public class GroupRejoinRequest {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long groupId;
    private Long userId;
    private String status;
    private Long handledBy;
    private LocalDateTime createdAt;
    private LocalDateTime handledAt;
}
