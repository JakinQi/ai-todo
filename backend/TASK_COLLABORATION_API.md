# 任务编辑与协作事项接口补充

本次不新增数据库字段，继续使用 `due_at` 和现有成员/归档状态。

## 截止时间清除

个人任务 `PATCH /api/tasks/{id}` 和团队任务 `PATCH /api/groups/{groupId}/tasks/{taskId}` 使用相同约定：

- 省略 `dueAt`、省略或传 false 的 `clearDueAt`：不修改原截止时间。
- `dueAt` 为合法日期时间：设置或修改时间。
- `clearDueAt: true`：显式把数据库 `due_at` 更新为 NULL。
- 同时传 `clearDueAt: true` 和非空 `dueAt`：400。
- 只传 `dueAt: null` 仍表示不修改，避免旧客户端误清空。

前端任务编辑器点击“清除截止时间”只清空草稿，点击保存才提交清除请求。更换日期后保存则提交新时间。
清除成功后重新查询得到 null，不能只更新页面显示。

## 我的协作事项

`GET /api/group-collaborations/me?page=1&size=20`，size 在 1～50 之间。

响应包含 `records/page/size/total/pages`。每个事项包含：

- `id`、`kind`：kind 为 TASK 或 STEP；两类事项 ID 可能相同，前端使用 kind+id 作为唯一键。
- `groupId/groupName`：所属工作组。
- `taskId/taskTitle`：父任务，用于跳转任务详情。
- `title/status`：当前事项标题、状态；未完成步骤 status 为 TODO。
- `taskStatus`：父任务状态。父任务已完成但步骤未完成时，步骤仍展示为个人协作待办。
- `priority/dueAt`：任务字段；步骤暂时沿用父任务的优先级和截止时间，不虚构独立字段。

查询仅包含当前用户负责的 TODO/IN_PROGRESS 任务，以及 completed=false 的独立步骤。
必须同时符合成员状态 ACTIVE、工作组状态 ACTIVE；退出/移除/归档后不再显示，原负责人历史不改写。
默认截止时间从近到远，无截止时间排最后；同时间使用组、任务、类型、ID 固定顺序分页。
点击事项时重新通过组和任务详情接口验证访问权，步骤事项会定位到对应步骤。

## 团队任务搜索、筛选和排序

沿用 `GET /api/groups/{groupId}/tasks`，保留原 page/size 参数，新增：

| 参数 | 值与含义 |
| --- | --- |
| keyword | 标题包含的文字，首尾空白会去除；按普通文字匹配，百分号不是通配符 |
| status | TODO、IN_PROGRESS、DONE；不传表示全部 |
| assigneeFilter | ALL（默认）、MEMBER、UNASSIGNED、LEFT |
| assigneeId | 只在 MEMBER 筛选下提供，必须是该组现有或历史成员 ID |
| sortBy | CREATED_AT（默认）、DUE_AT、PRIORITY |
| sortDirection | ASC、DESC（默认） |

LEFT 表示 assignee_id 非空，但没有 ACTIVE 成员关系。未分配不算负责人已退出。
截止时间排序始终把 NULL 放最后，优先级按 LOW/MEDIUM/HIGH 的实际高低排序，不按字母顺序。
筛选、排序先在数据库执行，再分页；非法筛选、排序参数返回 400。

## 修改工作组资料

`PATCH /api/groups/{groupId}`，请求可包含 name（最多100字）、description（最多500字）。
省略字段表示不修改；空白 name 返回400；description 传空字符串表示清空描述。
仅 ACTIVE 工作组的 OWNER/ADMIN 可修改，MEMBER 返回403，归档组返回409。
沿用原有 owner_id+name 唯一约束，同一负责人名下重复组名返回409。
成功返回更新后的 GroupResponse，前端同步导航及组详情中的名称和描述。

## 完成任务前提醒

- 个人：`GET /api/tasks/{id}/completion-preview`
- 团队：`GET /api/groups/{groupId}/tasks/{taskId}/completion-preview`

返回 `taskId` 和 `unfinishedStepCount`，查询沿用任务读取权限。
前端标记 DONE 前读取预览；存在未完成步骤时显示“取消/继续完成任务”。取消不发状态更新，确认后调用原状态接口。
读取失败不自动提交 DONE，允许重试。该接口是当时状态的提示，不是强制完成前置条件，也不会锁定步骤。
直接使用状态 API 仍可完成任务；完成或重新打开任务都不会自动修改步骤状态。

## 验证

后端独立数据库测试：`mvn -o -Dtest=GroupLifecycleIntegrationTest test`。
前端逻辑测试：在 frontend 运行 `npm test`；构建验证：`npm run build`。
真实部署仍应使用 MySQL 检查新查询，并实际走个人/团队清除时间、协作事项跳转、退出后消失、筛选和完成提醒流程。
