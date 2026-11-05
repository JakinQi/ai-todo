package com.qijx.aitodo.group.entity;

import java.time.LocalDateTime;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

@Data
@TableName("group_task_steps")
public class GroupTaskStep {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long groupTaskId;
    private Long creatorId;
    private Long assigneeId;
    private String title;
    private Boolean completed;
    private LocalDateTime completedAt;
    private Integer stepOrder;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
