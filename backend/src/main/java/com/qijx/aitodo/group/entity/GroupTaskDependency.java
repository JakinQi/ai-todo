package com.qijx.aitodo.group.entity;

import java.time.LocalDateTime;
import com.baomidou.mybatisplus.annotation.*;
import lombok.Data;

@Data
@TableName("group_task_dependencies")
public class GroupTaskDependency {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long groupId;
    private Long taskId;
    private Long prerequisiteTaskId;
    private String reason;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
