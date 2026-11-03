# 工作组分配管理与分配通知

本次沿用已有表结构，无需数据库迁移。成员退出或被移除时，任务和步骤原负责人继续保留；仅主动分配或已有恢复流程会修改分配。

## 分配管理

入口：工作组的「协作管理 → 分配管理」，仅 OWNER / ADMIN 可使用。

### 查询待处理事项

`GET /api/groups/{groupId}/assignment-items`

查询参数：

| 参数 | 可选值 | 默认值 |
| --- | --- | --- |
| kind | ALL / TASK / STEP | ALL |
| assignment | ALL / LEFT / UNASSIGNED | ALL |
| page | 至少 1 | 1 |
| size | 1 到 50 | 20 |

返回 `records / page / size / total / pages`。每项包含 `id`、`kind`、`groupId`、`taskId`、`taskTitle`、`title`、`assigneeId`、`assigneeName`、`assignmentStatus`、`status`、`taskStatus`、`updatedAt`。

- TASK：仅 TODO / IN_PROGRESS 且负责人为空或不是当前 ACTIVE 成员。
- STEP：仅未完成且负责人为空或不是当前 ACTIVE 成员。
- 步骤与父任务独立筛选：父任务有有效负责人，甚至父任务已 DONE，未完成的异常分配步骤仍会出现。
- 查询不会修改任何分配。归档工作组的在组管理员可以只读查询，不能分配。

### 单项或批量分配

`PATCH /api/groups/{groupId}/assignment-items`

```json
{
  "assigneeId": 4,
  "items": [
    { "kind": "TASK", "id": 10, "expectedAssigneeId": 3 },
    { "kind": "STEP", "id": 25, "expectedAssigneeId": null }
  ]
}
```

- `assigneeId` 必须是当前 ACTIVE 成员。一项也是同一个接口；解除分配继续使用原有任务、步骤负责人接口。
- `items` 为 1 到 100 项，类型与编号组合不得重复。
- `expectedAssigneeId` 来自清单中的原负责人，未分配时传 null，防止覆盖别人刚完成的分配。
- 后端重新校验组归属、未完成状态、当前负责人及其成员状态。
- 全部修改和通知使用同一事务，并复用现有工作组行锁，与离组、移除、归档和恢复串行协调。
- 全部成功返回 `{"updatedCount": 2}`。任何一项失败都整体回滚。
- 400：请求不合法、重复项或目标不是有效成员；403：普通成员；404：无访问权或事项不属于该组；409：归档或事项已变化。收到 409 后应刷新并重新选择。

前端全选作用于当前页；切换筛选、页码或刷新时清空选择，避免对不可见的旧清单误操作。

## 分配通知

复用 `GET /api/group-notifications` 和原有已读接口，旧通知、已读状态及生命周期通知不变。

覆盖已有任务/步骤的创建时分配、后续变更、解除分配，以及批准重新加入或接受重新邀请时恢复选中的未完成事项。

- 新负责人收到分配通知，仍在组内的原负责人收到转交或解除分配通知。
- 负责人无实际变化不发通知；离组成员不收新分配通知；归档工作组不能执行分配。
- 批量变更按接收人汇总；仅当 JSON 接近 MySQL TEXT 字节上限时拆分，避免中文长标题导致整批保存失败。
- 恢复通知在成员重新变为 ACTIVE 后发送，仅包含实际选择恢复的未完成任务或步骤，不包含已完成或未恢复事项。

新增类型：`ASSIGNMENT_CHANGED`、`ASSIGNMENTS_CHANGED`、`ASSIGNMENTS_RESTORED`。

`payload` 仍是 JSON 字符串，内容包括 `groupName` 和 `items`。每项包含类型、事项编号、所属任务编号和名称、事项标题、原/新负责人编号和名称，以及对接收人的变更类型：`ASSIGNED / TRANSFERRED / UNASSIGNED / RESTORED`。

前端展示工作组、变更内容和时间，按事项跳转任务详情；步骤通知定位具体步骤。访问前重新检查当前资源权限与步骤是否存在，失效链接展示提示，不影响其他通知。无当前成员权限时，后端继续使用既有的历史 payload 隐去规则。
