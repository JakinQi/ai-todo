package com.qijx.aitodo.group.mapper;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.qijx.aitodo.group.dto.GroupTaskResponse;
import com.qijx.aitodo.group.dto.GroupTaskQuery;
import com.qijx.aitodo.group.dto.CollaborationItemResponse;
import com.qijx.aitodo.group.entity.GroupTask;

@Mapper
public interface GroupTaskMapper extends BaseMapper<GroupTask>{
    @Select("""
            <script>
            SELECT
                task.id,
                task.group_id AS groupId,
                task.creator_id AS creatorId,
                creator.username AS creatorName,
                task.assignee_id AS assigneeId,
                assignee.username AS assigneeName,
                (task.assignee_id IS NOT NULL AND NOT EXISTS (
                    SELECT 1 FROM task_group_members membership
                    WHERE membership.group_id = task.group_id
                        AND membership.user_id = task.assignee_id AND membership.status = 'ACTIVE'
                )) AS assigneeLeft,
                task.title,
                task.description,
                task.status,
                task.priority,
                task.due_at AS dueAt,
                task.created_at AS createdAt,
                task.updated_at AS updatedAt
            FROM group_tasks task
            INNER JOIN users creator
                ON creator.id = task.creator_id
            LEFT JOIN users assignee
                ON assignee.id = task.assignee_id
            WHERE task.group_id = #{groupId}
            <if test="query.keyword != null and query.keyword != ''">
                AND LOCATE(#{query.keyword}, task.title) > 0
            </if>
            <if test="query.status != null">AND task.status = #{query.status}</if>
            <choose>
                <when test="query.assigneeFilter == 'UNASSIGNED'">AND task.assignee_id IS NULL</when>
                <when test="query.assigneeFilter == 'LEFT'">
                    AND task.assignee_id IS NOT NULL AND NOT EXISTS (
                        SELECT 1 FROM task_group_members m WHERE m.group_id = task.group_id
                            AND m.user_id = task.assignee_id AND m.status = 'ACTIVE'
                    )
                </when>
                <when test="query.assigneeFilter == 'MEMBER'">AND task.assignee_id = #{query.assigneeId}</when>
            </choose>
            ORDER BY
            <choose>
                <when test="query.sortBy == 'DUE_AT'">(task.due_at IS NULL) ASC, task.due_at</when>
                <when test="query.sortBy == 'PRIORITY'">
                    CASE task.priority WHEN 'HIGH' THEN 3 WHEN 'MEDIUM' THEN 2 ELSE 1 END
                </when>
                <otherwise>task.created_at</otherwise>
            </choose>
            <choose><when test="query.sortDirection == 'ASC'">ASC</when><otherwise>DESC</otherwise></choose>,
            task.id DESC
            </script>
            """)
    Page<GroupTaskResponse> selectGroupTaskPage(
        Page<GroupTaskResponse> page,
        @Param("groupId") Long groupId,
        @Param("query") GroupTaskQuery query
    );

    @Select("""
            SELECT
                task.id,
                task.group_id AS groupId,
                task.creator_id As creatorId,
                creator.username AS creatorName,
                task.assignee_id AS assigneeId,
                assignee.username AS assigneeName,
                (task.assignee_id IS NOT NULL AND NOT EXISTS (
                    SELECT 1 FROM task_group_members membership
                    WHERE membership.group_id = task.group_id
                        AND membership.user_id = task.assignee_id AND membership.status = 'ACTIVE'
                )) AS assigneeLeft,
                task.title,
                task.description,
                task.status,
                task.priority,
                task.due_at AS dueAt,
                task.created_at AS createdAt,
                task.updated_at AS updatedAt
            FROM group_tasks task
            INNER JOIN users creator
                ON creator.id = task.creator_id
            LEFT JOIN users assignee
                ON assignee.id = task.assignee_id
            WHERE task.group_id = #{groupId}
                AND task.id = #{taskId}
            """)
    GroupTaskResponse selectGroupTaskDetail(
        @Param("groupId") Long groupId,
        @Param("taskId") Long taskId
    );

    @Select("""
        SELECT work.* FROM (
            SELECT t.id, 'TASK' AS kind, g.id AS group_id, g.name AS group_name,
                   t.id AS task_id, t.title AS task_title, t.title, t.status,
                   t.status AS task_status, t.priority, t.due_at
            FROM group_tasks t
            JOIN task_groups g ON g.id = t.group_id AND g.status = 'ACTIVE'
            JOIN task_group_members m ON m.group_id = g.id AND m.user_id = #{userId} AND m.status = 'ACTIVE'
            WHERE t.assignee_id = #{userId} AND t.status IN ('TODO', 'IN_PROGRESS')
            UNION ALL
            SELECT s.id, 'STEP' AS kind, g.id AS group_id, g.name AS group_name,
                   t.id AS task_id, t.title AS task_title, s.title, 'TODO' AS status,
                   t.status AS task_status, t.priority, t.due_at
            FROM group_task_steps s
            JOIN group_tasks t ON t.id = s.group_task_id
            JOIN task_groups g ON g.id = t.group_id AND g.status = 'ACTIVE'
            JOIN task_group_members m ON m.group_id = g.id AND m.user_id = #{userId} AND m.status = 'ACTIVE'
            WHERE s.assignee_id = #{userId} AND s.completed = false
        ) work
        ORDER BY (work.due_at IS NULL), work.due_at, work.group_id, work.task_id, work.kind, work.id
        """)
    Page<CollaborationItemResponse> selectMyCollaborations(Page<CollaborationItemResponse> page,
                                                         @Param("userId") Long userId);
}
