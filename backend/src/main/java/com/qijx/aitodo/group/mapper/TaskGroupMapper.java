package com.qijx.aitodo.group.mapper;

import java.util.List;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.qijx.aitodo.group.dto.GroupResponse;
import com.qijx.aitodo.group.dto.GroupFormerResponse;
import com.qijx.aitodo.group.entity.TaskGroup;

@Mapper
public interface TaskGroupMapper extends BaseMapper<TaskGroup>{
    @Select("SELECT * FROM task_groups WHERE id = #{groupId} FOR UPDATE")
    TaskGroup lockById(@Param("groupId") Long groupId);

    @Select("""
            SELECT
                g.id,
                g.name,
                g.description,
                g.owner_id,
                g.creator_id,
                g.status,
                g.archived_at,
                m.role AS current_user_role,
                g.created_at,
                g.updated_at
            FROM task_groups g
            INNER JOIN task_group_members m
                ON m.group_id = g.id
            WHERE m.user_id = #{userId}
                AND m.status = 'ACTIVE'
                AND g.status = 'ACTIVE'
            ORDER BY g.created_at DESC
            """)
    List<GroupResponse> selectGroupsByMemberUserId(
        @Param("userId") Long userId
    );

    @Select("""
            SELECT g.id, g.name, g.description, g.owner_id, g.creator_id, g.status, g.archived_at,
                   m.role AS current_user_role, g.created_at, g.updated_at
            FROM task_groups g JOIN task_group_members m ON m.group_id = g.id
            WHERE m.user_id = #{userId} AND m.status = 'ACTIVE' AND g.status = 'ARCHIVED'
            ORDER BY g.archived_at DESC, g.id DESC
            """)
    List<GroupResponse> selectArchivedGroups(@Param("userId") Long userId);

    @Select("""
            SELECT g.id, g.name, m.status AS membershipStatus
            FROM task_groups g JOIN task_group_members m ON m.group_id = g.id
            WHERE m.user_id = #{userId} AND m.status IN ('LEFT', 'REMOVED')
                AND g.status = 'ACTIVE'
            ORDER BY g.id DESC
            """)
    List<GroupFormerResponse> selectFormerGroups(@Param("userId") Long userId);

    @Select("""
            SELECT
                g.id,
                g.name,
                g.description,
                g.owner_id,
                g.creator_id,
                g.status,
                g.archived_at,
                m.role AS current_user_role,
                g.created_at,
                g.updated_at
            FROM task_groups AS g
            INNER JOIN task_group_members m
                ON m.group_id = g.id
            WHERE g.id = #{groupId}
                AND m.user_id = #{userId}
                AND m.status = 'ACTIVE'
            """)
    GroupResponse selectGroupResponseByIdAndMemberUserId(
        @Param("groupId") Long groupId,
        @Param("userId") Long userId
    );
}
