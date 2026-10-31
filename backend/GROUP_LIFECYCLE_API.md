# 工作组生命周期：后端接口与验收

本次交付包含成员退出/移除、团队步骤 CRUD、重新加入、所有权转让、解散归档及站内通知。
所有接口沿用现有 Bearer JWT；当前用户由认证上下文取得，请求体不接受操作者 ID。
前端页面尚未接入这些新增接口，下列行为是后端能力和前端联调约定。

## 数据库升级

- 新数据库：使用 `database/schema.sql`。
- 已有数据库：停止旧后端，备份后，在目标 MySQL 数据库执行一次
  `database/migrations/20261031_group_lifecycle.sql`，再启动新后端。
- 两个脚本不要对同一个数据库重复执行；迁移不是自动启动动作，没有接入 Flyway。
- 迁移保留原有任务、步骤、邀请和现有成员。原成员关系默认标记 `ACTIVE`。
- 旧代码物理删除过的成员行，如果仍有任务/步骤创建、负责人或已接受邀请证据，迁移补建
  `LEFT` 关系，不授予访问权。无任何证据的旧成员无法从现有数据推断恢复。
- 补建记录的 `joined_at` 使用组创建时间作为占位，`left_at` 保持 NULL，不能当成真实历史时间。
- 历史工作组创建者使用迁移前的 `owner_id` 回填；之后转让不会改写 `creator_id`。
- MySQL DDL 会隐式提交。若迁移中途失败，应先检查已生效的字段，再续做剩余语句，不能直接整份重跑。
- 本次没有连接真实 MySQL 执行迁移；测试在 H2 的 MySQL 兼容模式中创建新结构并运行真实 Mapper。

## 模型与权限

- 工作组状态：`ACTIVE`、`ARCHIVED`；解散时间为 `archivedAt`。
- 成员状态：`ACTIVE`、`LEFT`、`REMOVED`；保留一条 `(group_id,user_id)` 唯一关系。
- 退出/移除只修改成员状态，不修改任务/步骤的负责人、创建者或完成状态。
- 任务与步骤响应新增 `assigneeLeft`；为 true 时前端在姓名旁显示“已退出”。
- `GET /api/groups` 仅返回活跃工作组，`GET /api/groups/archived` 单独返回历史工作组。
- 归档后冻结成员关系：解散时 ACTIVE 的成员可以读取详情、成员、任务和步骤；此前离组者仍返回 404。
- 归档后所有组内写接口返回 409，不提供恢复接口。
- OWNER 可移除 ADMIN/MEMBER；ADMIN 只能移除 MEMBER；成员可主动退出，OWNER 不可直接退出。
- 任务原有管理权限不变。团队步骤由 OWNER/ADMIN 或父任务负责人管理；仅负责步骤的成员只能修改该步骤完成状态。

## 退出与移除

| 方法 | 路径 | 用途 |
| --- | --- | --- |
| GET | `/api/groups/{groupId}/members/{userId}/departure-preview` | 自己退出或管理者移除前，读取未完成事项 |
| DELETE | `/api/groups/{groupId}/members/me` | 当前 ADMIN/MEMBER 主动退出，成功 204 |
| DELETE | `/api/groups/{groupId}/members/{userId}` | 管理者移除成员，成功 204 |

预览响应为 `groupId`、`userId`、`snapshot`、`tasks`、`steps`：

- `tasks`：当前由该用户负责且状态为 TODO/IN_PROGRESS 的任务，含 id/title/status/updatedAt。
- `steps`：独立检查负责人、completed=false，含 id/taskId/taskTitle/title/updatedAt。
- 预览用于确认提示；最终 DELETE 不因仍有未完成工作而拒绝。确认文字应说明权限会撤销、负责人保留。
- 退出后通知当前 OWNER/ADMIN；移除还会向被移除者发送明确结果。通知不产生强制处理待办。
- 待处理转让的接收者离组时，转让会取消并通知发起者。

## 重新加入

| 方法 | 路径 | 用途 |
| --- | --- | --- |
| GET | `/api/groups/former` | 当前用户曾加入、现已离开的活跃组，只返回最低限度组信息 |
| POST | `/api/groups/{groupId}/rejoin-requests` | 申请重新加入，返回申请记录，201 |
| GET | `/api/group-rejoin-requests/me` | 当前用户最近 100 条申请及处理结果 |
| GET | `/api/groups/{groupId}/rejoin-requests` | OWNER/ADMIN 查询待处理申请 |
| GET | `/api/groups/{groupId}/former-members` | OWNER/ADMIN 查询离组用户 ID、姓名、状态与离组时间 |
| GET | `/api/groups/{groupId}/members/{userId}/recovery-candidates` | 管理者读取当前可恢复任务和步骤，含 snapshot |
| POST | `/api/groups/{groupId}/rejoin-requests/{requestId}/approve` | 批准并一次性处理恢复选择，204 |
| POST | `/api/groups/{groupId}/rejoin-requests/{requestId}/reject` | 拒绝，204 |

批准请求：

```json
{
  "snapshot": "从最新 recovery-candidates 响应原样取得",
  "restoreTaskIds": [101],
  "restoreStepIds": [201, 202]
}
```

两个列表必须提供，允许空列表，不允许重复 ID、其他组 ID 或非候选项 ID。
前端初次显示时全部不选，可提供全选/清空，并展示“恢复 N 项、解除分配 M 项”。

候选只包括当前仍指向该用户的未完成任务/步骤。批准时：

1. 已勾选项继续由该用户负责。
2. 未勾选项的负责人显式更新为数据库 NULL。
3. 已转交他人或已完成的历史项不被改写。
4. 成员恢复 ACTIVE，角色为 MEMBER；以前是 ADMIN 也不自动恢复管理员权限。
5. 以上分配、成员状态、申请结果和通知在同一事务中提交；任一步失败全部回滚。
6. snapshot 不匹配返回 409，前端必须刷新候选、重新确认，不能自动重发旧审批。

### 管理者邀请离组用户

沿用 `POST /api/groups/{groupId}/invitations`。邀请全新用户仍只需要 `account`。
邀请历史成员时，管理者必须先读取恢复候选，并提交：

```json
{
  "account": "username 或 email",
  "recoverySnapshot": "最新候选 snapshot",
  "restoreTaskIds": [101],
  "restoreStepIds": []
}
```

恢复选择保存在邀请中，用户接受时才与成员加入一起生效。接受前任务变动返回 409，不覆盖新分配。
管理者可通过 `DELETE /api/groups/{groupId}/invitations/{invitationId}` 撤销过期邀请，再刷新选择重新发送。
旧版本已存在的历史成员邀请没有恢复选项，迁移会将其取消，需重新邀请。
邀请接受时还检查邀请者仍是有效 OWNER/ADMIN，不能使用离组管理者的旧邀请绕过审批。

## 团队步骤

路径前缀：`/api/groups/{groupId}/tasks/{taskId}/steps`。

| 方法 | 后缀 | 用途/请求体 |
| --- | --- | --- |
| GET | 无 | 查询步骤，按 stepOrder、id 排序 |
| POST | 无 | 创建：title、stepOrder（>=0）、可空 assigneeId，201 |
| PATCH | `/{stepId}` | 修改 title、stepOrder |
| PATCH | `/{stepId}/assignee` | `{"assigneeId":123}` 分配；null 取消 |
| PATCH | `/{stepId}/completed` | `{"completed":true}` 完成，false 重新打开 |
| DELETE | `/{stepId}` | 删除，204 |

不传 assigneeId 表示未分配，不自动继承父任务负责人。不同步骤可有相同标题、相同排序值，按 id 稳定排序。
所有步骤操作都校验 groupId → taskId → stepId 关系；不能拿其他任务或其他组的步骤 ID 操作。
新负责人必须是当前有效成员；父任务重新分配不会改写步骤负责人。

## 所有权转让

| 方法 | 路径 | 用途 |
| --- | --- | --- |
| POST | `/api/groups/{groupId}/ownership-transfers` | OWNER 提交 `{"recipientId":123}`，返回申请，201 |
| GET | `/api/group-ownership-transfers/me` | 本人发起或收到的最近 100 条转让 |
| POST | `/api/group-ownership-transfers/{id}/accept` | 接收方接受，204 |
| POST | `/api/group-ownership-transfers/{id}/reject` | 接收方拒绝，204 |

同组同时仅允许一条 PENDING 转让。待处理时不改变角色。
接受后接收方成为唯一 OWNER、旧 OWNER 变为 MEMBER，旧 OWNER 不自动退出。
拒绝不改变角色。重复处理返回 409；接收方离组后的旧申请不能重新生效。
现有 `(owner_id,name)` 唯一约束继续保留，接收方已有同名组时返回 409，不能静默改名。

## 解散归档

`POST /api/groups/{groupId}/archive`，仅 OWNER，成功 204。
前端在提交前应二次确认。后端写入 ARCHIVED 和 archivedAt，保留数据，并通知解散时成员。
待处理邀请、重新加入申请和转让取消。重复解散或任何组内写操作返回 409。

归档详情、成员、任务和步骤仍使用现有 GET 路径；数据响应包含 status/archivedAt，前端据此显示只读。
历史入口读取 `GET /api/groups/archived`，不能把历史组混入普通列表或活跃团队待办统计。
本次未增加跨工作组团队待办统计接口，现有个人 TODO 统计不读取团队任务。

## 站内通知

- `GET /api/group-notifications?beforeId=0`：返回本人的最新 50 条；下一页使用上页最后一条 id 作为 beforeId。
- `PATCH /api/group-notifications/{id}/read`：标记自己的通知为已读，成功 204，可重复调用。
- 字段：id、groupId、type、resourceId、message、payload、readAt、createdAt。
- payload 为 JSON 字符串；离组通知包含当时任务/步骤快照，其他通知包含申请或转让资源 ID。
- 用户不再有该组读取权限时，通知 payload 返回 `{}`，防止通过历史通知继续查看内部事项。
- 通知没有额外授权效果；点击后的详情与处理接口仍执行现有成员和归档权限检查。

## 并发与事务

工作组写操作先锁定同一条 task_groups 记录，事务结束后释放。该锁覆盖成员变动、邀请、任务、步骤、审批和归档。
事务采用 READ_COMMITTED，避免等待锁后仍读取到旧快照。候选摘要还包含成员版本和候选事项内容、更新时间，拒绝过期审批。
原有数据库唯一约束继续防止重复成员。通知与业务变化同事务写入，失败不留下半完成状态。

## 自动测试与手工验收

在 backend 中运行：

```bash
mvn -o -Dtest=GroupLifecycleIntegrationTest test
```

测试使用独立 H2 内存库和实际 MyBatis Mapper，不连接真实 MySQL、Redis 或 LLM。
MockMvc 验证部分 HTTP 路由、参数校验与旧链接拒绝；事务测试验证通知失败时恢复操作整体回滚。
现有 `AiTodoApplicationTests` 是全应用上下文测试，仍需项目原有外部服务配置。

| 需求场景 | 后端验收路径 |
| --- | --- |
| A1 | 无任务成员预览 → DELETE me → GET group 返回 404，管理者收到通知 |
| A2 | 两项任务、一个步骤预览 → 仍然退出 → 管理者读取 assigneeLeft=true |
| A3 | ADMIN 主动退出，同样保留未完成任务负责人 |
| A4 | ADMIN 移除 ADMIN 返回 403；移除 OWNER 返回 409 |
| A5 | OWNER 移除 ADMIN、ADMIN 移除 MEMBER 成功，移除者获得结果通知 |
| A6 | 不执行通知处理，重新 GET 任务仍保留离组负责人 |
| A7 | 把离组 B 的任务分配给 C，新的恢复候选中不再有该任务 |
| A8 | 批准时选择部分任务/步骤，未选择项 NULL，已改派项保持 C |
| A9 | DONE 任务、completed=true 步骤不参与恢复清单，历史负责人不变 |
| A10 | 拒绝转让后 OWNER 及成员角色不变 |
| A11 | 接受转让后仅一个 OWNER，原 OWNER 为在组 MEMBER |
| A12 | 解散后活跃列表为空、历史列表包含该组，各写接口返回 409 |
| A13 | 解散时成员继续 GET 详情与任务步骤，数据只读 |
| A14 | 解散前已退出者不出现在其历史列表，旧详情 GET 返回 404 |
| A15 | 重复审批返回 409；旧任务/步骤链接不绕过权限；并发接受转让仅一次成功 |

这些场景有后端集成测试覆盖。真实 MySQL 的增量迁移和前端页面交互仍需部署后联调验收。

## 实现约定和后续边界

- 重新加入统一为 MEMBER；提升为 ADMIN 继续由 OWNER 通过原角色接口单独操作。
- 不自动恢复归档工作组、不自动恢复所有旧负责人、不强制创建管理员待办。
- 不实现前端页面、外部推送、AI Agent、操作时间线或复杂权限框架。
- 若业务希望接收方拥有同名组时也能转让，需要单独决定工作组命名唯一规则。
