package com.qijx.aitodo.today.mapper;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import org.apache.ibatis.annotations.*;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.qijx.aitodo.today.dto.TodayItemResponse;
import com.qijx.aitodo.today.entity.TodayPlanItem;

@Mapper
public interface TodayPlanMapper extends BaseMapper<TodayPlanItem> {
    @Insert("""
        INSERT INTO today_plan_items(user_id, plan_date, kind, resource_id, membership_version, created_at)
        VALUES(#{userId}, #{planDate}, #{kind}, #{resourceId}, #{membershipVersion}, #{createdAt})
        ON DUPLICATE KEY UPDATE membership_version = #{membershipVersion}
        """)
    void savePlan(TodayPlanItem item);

    @Select("""
        <script>
        SELECT work.* FROM (
            SELECT t.id, 'PERSONAL' AS kind, NULL AS group_id, NULL AS group_name,
                   t.id AS task_id, t.title AS task_title, t.title, t.status, t.priority, t.due_at,
                   (p.id IS NOT NULL) AS manual, t.recurrence_rule_id, t.recurrence_label, t.occurrence_date
            FROM tasks t
            LEFT JOIN today_plan_items p ON p.user_id = t.user_id AND p.plan_date = #{date}
                AND p.kind = 'PERSONAL' AND p.resource_id = t.id
            WHERE t.user_id = #{userId} AND ((t.due_at &lt; #{tomorrow}
                AND (#{includeOverdue} = true OR t.due_at &gt;= #{start})) OR p.id IS NOT NULL
                OR (t.recurrence_rule_id IS NOT NULL AND t.occurrence_date = #{date}))
                AND (t.status != 'DONE' OR (t.completed_at &gt;= #{start} AND t.completed_at &lt; #{tomorrow}))
            UNION ALL
            SELECT t.id, 'GROUP_TASK' AS kind, g.id AS group_id, g.name AS group_name,
                   t.id AS task_id, t.title AS task_title, t.title, t.status, t.priority, t.due_at,
                   (p.id IS NOT NULL) AS manual, NULL AS recurrence_rule_id, NULL AS recurrence_label,
                   NULL AS occurrence_date
            FROM group_tasks t
            JOIN task_groups g ON g.id = t.group_id AND g.status = 'ACTIVE'
            JOIN task_group_members m ON m.group_id = g.id AND m.user_id = #{userId} AND m.status = 'ACTIVE'
            LEFT JOIN today_plan_items p ON p.user_id = #{userId} AND p.plan_date = #{date}
                AND p.kind = 'GROUP_TASK' AND p.resource_id = t.id AND p.membership_version = m.membership_version
            WHERE t.assignee_id = #{userId} AND ((t.due_at &lt; #{tomorrow}
                AND (#{includeOverdue} = true OR t.due_at &gt;= #{start})) OR p.id IS NOT NULL)
                AND (t.status != 'DONE' OR (t.completed_at &gt;= #{start} AND t.completed_at &lt; #{tomorrow}))
            UNION ALL
            SELECT s.id, 'GROUP_STEP' AS kind, g.id AS group_id, g.name AS group_name,
                   t.id AS task_id, t.title AS task_title, s.title,
                   CASE WHEN s.completed = true THEN 'DONE' ELSE 'TODO' END AS status,
                   t.priority, t.due_at, (p.id IS NOT NULL) AS manual,
                   NULL AS recurrence_rule_id, NULL AS recurrence_label, NULL AS occurrence_date
            FROM group_task_steps s
            JOIN group_tasks t ON t.id = s.group_task_id
            JOIN task_groups g ON g.id = t.group_id AND g.status = 'ACTIVE'
            JOIN task_group_members m ON m.group_id = g.id AND m.user_id = #{userId} AND m.status = 'ACTIVE'
            LEFT JOIN today_plan_items p ON p.user_id = #{userId} AND p.plan_date = #{date}
                AND p.kind = 'GROUP_STEP' AND p.resource_id = s.id AND p.membership_version = m.membership_version
            WHERE s.assignee_id = #{userId} AND ((t.due_at &lt; #{tomorrow}
                AND (#{includeOverdue} = true OR t.due_at &gt;= #{start})) OR p.id IS NOT NULL)
                AND (s.completed = false OR (s.completed_at &gt;= #{start} AND s.completed_at &lt; #{tomorrow}))
        ) work
        ORDER BY (work.due_at IS NULL), work.due_at, work.kind, work.id
        </script>
        """)
    List<TodayItemResponse> selectForDate(@Param("userId") Long userId, @Param("date") LocalDate date,
            @Param("start") LocalDateTime start, @Param("tomorrow") LocalDateTime tomorrow,
            @Param("includeOverdue") boolean includeOverdue);
}
