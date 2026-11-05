package com.qijx.aitodo.today.entity;

import java.time.LocalDate;
import java.time.LocalDateTime;
import com.baomidou.mybatisplus.annotation.*;
import lombok.Data;

@Data
@TableName("today_plan_items")
public class TodayPlanItem {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long userId;
    private LocalDate planDate;
    private String kind;
    private Long resourceId;
    private Long membershipVersion;
    private LocalDateTime createdAt;
}
