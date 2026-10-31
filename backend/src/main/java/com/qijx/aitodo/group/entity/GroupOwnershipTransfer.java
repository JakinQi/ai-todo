package com.qijx.aitodo.group.entity;

import java.time.LocalDateTime;
import com.baomidou.mybatisplus.annotation.*;
import lombok.Data;

@Data
@TableName("group_ownership_transfers")
public class GroupOwnershipTransfer {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long groupId;
    private Long fromUserId;
    private Long toUserId;
    private Long toMembershipVersion;
    private String status;
    private LocalDateTime createdAt;
    private LocalDateTime handledAt;
}
