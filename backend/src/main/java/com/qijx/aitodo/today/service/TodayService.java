package com.qijx.aitodo.today.service;

import java.time.*;
import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.qijx.aitodo.group.entity.*;
import com.qijx.aitodo.group.mapper.*;
import com.qijx.aitodo.group.service.GroupAccessService;
import com.qijx.aitodo.task.entity.Task;
import com.qijx.aitodo.task.mapper.TaskMapper;
import com.qijx.aitodo.today.dto.*;
import com.qijx.aitodo.today.entity.TodayPlanItem;
import com.qijx.aitodo.today.mapper.TodayPlanMapper;

@Service
public class TodayService {
    private final TodayPlanMapper plans;
    private final TaskMapper tasks;
    private final GroupTaskMapper groupTasks;
    private final GroupTaskStepMapper groupSteps;
    private final GroupAccessService access;
    private final Clock clock;

    public TodayService(TodayPlanMapper plans, TaskMapper tasks, GroupTaskMapper groupTasks,
            GroupTaskStepMapper groupSteps, GroupAccessService access, Clock clock) {
        this.plans = plans;
        this.tasks = tasks;
        this.groupTasks = groupTasks;
        this.groupSteps = groupSteps;
        this.access = access;
        this.clock = clock;
    }

    public TodayResponse list(Long userId) {
        LocalDateTime now = LocalDateTime.now(clock);
        LocalDate date = now.toLocalDate();
        List<TodayItemResponse> eligible = plans.selectToday(userId, date, date.atStartOfDay(),
            date.plusDays(1).atStartOfDay());
        List<TodayItemResponse> records = new ArrayList<>();
        long completed = 0;
        for (TodayItemResponse item : eligible) {
            if ("DONE".equals(item.getStatus())) {
                completed++;
                continue;
            }
            item.setCategory("MANUAL");
            if (item.getDueAt() != null) {
                if (item.getDueAt().isBefore(now)) {
                    item.setCategory("OVERDUE");
                } else if (item.getDueAt().toLocalDate().equals(date)) {
                    item.setCategory("TODAY");
                }
            }
            records.add(item);
        }
        return new TodayResponse(date, eligible.size(), completed, records.size(), records);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void add(Long userId, String kind, Long id) {
        validateItem(kind, id);
        Long membershipVersion = null;
        if ("PERSONAL".equals(kind)) {
            Task task = tasks.selectOne(new LambdaQueryWrapper<Task>()
                .eq(Task::getId, id).eq(Task::getUserId, userId).last("FOR UPDATE"));
            if (task == null) {
                throw new ResponseStatusException(HttpStatus.NOT_FOUND, "个人任务不存在");
            }
            ensureUnfinished(!"DONE".equals(task.getStatus()));
        } else {
            GroupTask task;
            GroupTaskStep step = null;
            if ("GROUP_STEP".equals(kind)) {
                step = groupSteps.selectById(id);
                if (step == null) {
                    throw new ResponseStatusException(HttpStatus.NOT_FOUND, "步骤不存在");
                }
                task = groupTasks.selectById(step.getGroupTaskId());
            } else {
                task = groupTasks.selectById(id);
            }
            if (task == null) {
                throw new ResponseStatusException(HttpStatus.NOT_FOUND, "团队任务不存在");
            }
            Long groupId = task.getGroupId();
            access.lockActiveGroup(groupId);
            TaskGroupMember member = access.requireMember(userId, groupId);
            // Use a scoped query after waiting for the lock, not the cached preliminary selectById.
            task = groupTasks.selectOne(new LambdaQueryWrapper<GroupTask>()
                .eq(GroupTask::getId, task.getId()).eq(GroupTask::getGroupId, groupId));
            if (task == null) {
                throw new ResponseStatusException(HttpStatus.NOT_FOUND, "团队任务已删除");
            }
            Long assigneeId = task.getAssigneeId();
            if (step != null) {
                step = groupSteps.selectOne(new LambdaQueryWrapper<GroupTaskStep>()
                    .eq(GroupTaskStep::getId, step.getId()).eq(GroupTaskStep::getGroupTaskId, task.getId()));
                if (step == null) {
                    throw new ResponseStatusException(HttpStatus.NOT_FOUND, "步骤已删除");
                }
                assigneeId = step.getAssigneeId();
                ensureUnfinished(Boolean.FALSE.equals(step.getCompleted()));
            } else {
                ensureUnfinished(!"DONE".equals(task.getStatus()));
            }
            if (!userId.equals(assigneeId)) {
                throw new ResponseStatusException(HttpStatus.FORBIDDEN, "只能将自己负责的事项加入今日待办");
            }
            membershipVersion = member.getMembershipVersion();
        }
        TodayPlanItem plan = new TodayPlanItem();
        plan.setUserId(userId);
        plan.setPlanDate(LocalDate.now(clock));
        plan.setKind(kind);
        plan.setResourceId(id);
        plan.setMembershipVersion(membershipVersion);
        plan.setCreatedAt(LocalDateTime.now(clock));
        plans.savePlan(plan);
    }

    public void remove(Long userId, String kind, Long id) {
        validateItem(kind, id);
        plans.delete(new LambdaQueryWrapper<TodayPlanItem>()
            .eq(TodayPlanItem::getUserId, userId).eq(TodayPlanItem::getPlanDate, LocalDate.now(clock))
            .eq(TodayPlanItem::getKind, kind).eq(TodayPlanItem::getResourceId, id));
    }

    private void validateItem(String kind, Long id) {
        if (kind == null || !List.of("PERSONAL", "GROUP_TASK", "GROUP_STEP").contains(kind)
                || id == null || id < 1) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "今日事项类型或编号不合法");
        }
    }

    private void ensureUnfinished(boolean unfinished) {
        if (!unfinished) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "已完成事项不能加入今日未完成列表");
        }
    }
}
