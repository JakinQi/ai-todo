package com.qijx.aitodo.group.entity;

import java.time.LocalDateTime;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import lombok.Data;

@Data
@TableName("task_group_members")
public class TaskGroupMember {
    @TableId(type = IdType.AUTO)
    private Long id;

    private Long groupId;

    private Long userId;

    private String role;

    private String status;

    private Long membershipVersion;

    private LocalDateTime leftAt;

    private LocalDateTime joinedAt;
}
