# 今日待办与周期性个人任务

## 数据库与运行

已有数据库请在停止后端并备份后，依次执行一次：

1. `database/migrations/20261104_today_plans.sql`
2. `database/migrations/20261104_task_recurrence.sql`

新数据库直接执行完整 `database/schema.sql`，不要再执行上述增量脚本。开发过程中未对真实数据库执行迁移。

任务业务日期默认采用 `Asia/Shanghai`，由 `app.tasks.zone-id` 配置后端时区。前端以中国标准时间处理今日日期。部署时请保持前后端日期口径一致。

`completed_at` 仅在实际完成时记录，重新打开时清空，普通编辑不会改变完成日期。历史完成数据没有精确完成时间，因此保留空值，不把最后编辑时间伪装成完成时间；这些旧完成事项不计入“今日已完成”。迁移后的实际完成操作使用明确的完成时间。

## 统一今日待办

### 查询

`GET /api/today`

返回 `date / total / completed / remaining / records`。`records` 只包含未完成项；总数与已完成数量包含当天实际完成且符合当日范围的事项，不把过去全部完成记录算进今天。

每项包含：

- `kind`：PERSONAL / GROUP_TASK / GROUP_STEP。
- `id`、`taskId`、`title`、`taskTitle`。
- 团队事项的 `groupId`、`groupName`。
- `status`、`priority`、`dueAt`。
- `category`：OVERDUE / TODAY / MANUAL。
- `manual`：是否存在当前用户今天的手动计划。
- 个人周期实例的 `recurrenceRuleId`、`recurrenceLabel`。

今天截止、逾期或存在今日手动计划的事项进入范围，同一类型与编号只出现一次。团队事项要求当前用户仍是有效成员、仍为该事项负责人，并且工作组未归档。步骤独立筛选，即使父任务已完成，未完成步骤仍可进入今日待办。步骤的优先级和截止时间来自父任务。

分类优先级为：已经超过具体截止时刻 → 今天尚未到期 → 其他手动计划。

### 手动计划

- `PUT /api/today/items/{kind}/{id}`：加入服务器当前日期的个人计划，幂等，成功 204。
- `DELETE /api/today/items/{kind}/{id}`：移除当前用户今天的手动计划，成功 204。

只能加入自己的未完成个人任务，或者自己负责的未完成团队任务/步骤。不能替其他成员安排今日计划。

只修改 `today_plan_items`，不修改截止时间、任务状态或负责人。移除手动计划后，符合截止或逾期条件的事项仍会显示。昨天的手动计划不会自动延续；团队计划同时记录成员关系版本，离组后再加入不会恢复上一段成员关系中的手动计划。

删除或失去访问权的原始事项不会因残留计划记录而继续显示。

### 完成与详情

继续使用已有个人任务、团队任务和团队步骤详情、状态接口，不引入第二套任务状态系统。个人/团队任务完成前仍使用原完成预览和确认窗口；确认后不会强制完成剩余步骤。退出和归档规则保持不变。

## 周期性个人任务

### 规则与实例

重复规则和步骤模板独立保存；每一期生成普通 `tasks / task_steps` 记录。任务保存规则编号、发生日期和重复标识快照。

`task_recurrence_occurrences` 以规则和发生日期唯一，记录实例已经生成的事实；删除某期任务不会删除这条生成记录，也不会导致该期重新生成。

实例默认 TODO，步骤默认未完成。上一期未完成不会阻止新一期生成。历史实例编辑、完成、删除继续使用原任务接口，不会同步修改其他实例或规则模板。

### 接口

- `POST /api/task-recurrences`：新建规则，返回 `{rule, task}`；当前没有可生成实例时 `task` 为 null。
- `GET /api/task-recurrences`：查询自己的规则，包括暂停、停止及尚未产生实例的规则。
- `GET /api/task-recurrences/{id}`：查询规则及步骤模板。
- `PATCH /api/task-recurrences/{id}`：修改未来模板和重复设置。
- `PATCH /api/task-recurrences/{id}/status`：设置 ACTIVE / PAUSED / STOPPED。
- `POST /api/tasks/{taskId}/recurrence`：将自己的普通任务关联到新重复规则，不重置已有内容、状态或步骤。

规则请求字段：

```json
{
  "title": "整理学习笔记",
  "description": "回顾本周内容",
  "priority": "MEDIUM",
  "stepTitles": ["回顾", "整理", "检查"],
  "frequency": "WEEKLY",
  "weekdays": [7],
  "monthDay": null,
  "startDate": "2026-11-04",
  "dueTime": "20:00",
  "endDate": null
}
```

频率支持 DAILY、WEEKLY、MONTHLY、CUSTOM_WEEKDAYS。WEEKLY 恰好一个星期；自定义星期允许多个，1 为周一、7 为周日。MONTHLY 使用 1 到 31 的日期，遇到短月取月末。截止时间可不设置，不设置则实例没有截止时间。

标题和每个步骤 1 到 100 字符，描述最多 100 字符，步骤模板最多 100 项；步骤标题可以重复。结束日期不得早于开始日期。服务端会校验频率、日期、星期、优先级和用户归属。

### 生成与暂停

后端在应用就绪后及定时扫描时生成，不依赖网页访问。每条规则通过数据库锁协调，实例、步骤与生成记录在同一事务中保存。

默认每 60 秒扫描一次，可通过 `app.tasks.recurrence.interval-ms` 调整。`app.tasks.recurrence.scheduling-enabled=false` 仅用于隔离测试或明确禁用后台生成的环境，正常部署应保持启用。

只生成已到执行日期的当前有效实例，不提前批量创建未来任务。恢复运行时处理最近应执行的有效周期，不一次性补建停机期间的所有历史任务。

暂停不影响已生成实例；恢复从当前有效日期继续，不补建暂停期间任务。修改未来规则不会回写历史实例。STOPPED 是永久停止，不能恢复；历史实例仍然保留。

新实例继续参与现有搜索、筛选、统计、提醒和 AI 功能。仅在满足今天截止、逾期或手动计划条件时进入统一今日待办。
