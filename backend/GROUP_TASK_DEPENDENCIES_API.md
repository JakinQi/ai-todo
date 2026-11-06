# 团队任务阻塞提示与依赖链

## 范围与规则

第一版仅支持同一工作组内的团队任务依赖，不包含个人任务或步骤依赖。一个任务可以有多个前置任务，也可以被多个任务依赖。

阻塞是提示，不是新的任务状态，不额外禁止 TODO、IN_PROGRESS、DONE 之间的既有状态修改。未完成任务存在未完成前置任务时显示阻塞；所有直接前置任务完成后自动解除提示，不自动启动或完成后续任务。前置任务重新打开时，未完成的后续任务重新显示提示；已完成任务的历史状态不会被改写。

例如 B 依赖 A、C 依赖 B：A 完成后 B 就绪，但 C 仍等待 B。详情展示直接前置任务及其等待原因，同时展示直接和间接后续任务，汇合路径不会重复计数。

- OWNER、ADMIN 可以添加、修改原因、解除依赖。MEMBER（包括任务负责人）可以查看，但不能维护依赖关系，沿用任务基本信息的管理权限边界。
- 当前有效成员才能读取，离组或移除后不可访问。成员退出不删除任务、负责人或依赖关系。
- 已归档工作组只读。
- 拒绝自依赖、跨组依赖和任意长度的循环依赖，包括涉及已完成任务的循环。
- 同一关系唯一，PUT 和 DELETE 幂等。重复 PUT 可修改等待原因。
- 删除一个任务会级联移除其入边和出边，不删除其他任务；相关提示重新计算。这表示依赖被移除，不表示前置任务已经完成。

## 数据库

新建数据库执行 `database/schema.sql`。已有数据库备份后执行一次 `database/migrations/20261106_group_task_dependencies.sql`，不要重新执行完整 schema。

新增 `group_task_dependencies`：`group_id / task_id / prerequisite_task_id / reason / created_at / updated_at`，以及主键 `id`。`task_id` 是等待方，`prerequisite_task_id` 是被等待方。原因最多 200 字符，空值规范化为空字符串。

唯一约束保证同一关系不重复，CHECK 拒绝自依赖，外键保证引用存在；同组和无环规则由 Service 校验。沿用工作组行锁与 READ_COMMITTED 事务，把校验和写入放在同一事务内，防止并发添加相反关系形成循环。

## 接口

所有接口使用已有 JWT 登录，当前用户从 `@AuthenticationPrincipal` 获取，不接收请求中的用户 ID。

### 查询

`GET /api/groups/{groupId}/tasks/{taskId}/dependencies`，200：

```json
{
  "taskId": 20,
  "blocked": true,
  "prerequisites": [
    {"taskId": 10, "title": "完成接口", "status": "IN_PROGRESS", "blocking": true, "reason": "等待接口后开展联调"}
  ],
  "dependents": [
    {"taskId": 30, "title": "回归测试", "status": "TODO", "distance": 1, "blocked": true}
  ]
}
```

`distance` 为最短依赖层数；`dependents` 包含已完成的后续任务，但其 `blocked` 为 false。`blocking` 表示这条直接关系当前是否阻塞本任务。

原团队任务列表、详情及写入返回增加 `blocked / blockerCount`，实时查询而不持久化阻塞字段。

### 添加或修改原因

`PUT /api/groups/{groupId}/tasks/{taskId}/dependencies/{prerequisiteId}`，请求 `{"reason":"等待接口"}`，成功 204。`{}` 表示默认空原因。只修改关系，不修改任务状态、步骤或负责人。

### 解除关系

`DELETE /api/groups/{groupId}/tasks/{taskId}/dependencies/{prerequisiteId}`，成功 204。

非法编号、自依赖、原因过长返回 400；有效成员但不是管理员返回 403；任务不属于工作组、资源不存在或无成员权限返回 404；循环依赖或归档工作组写入返回 409。

## 前端

团队任务详情的「任务依赖」展示等待原因、前置任务状态和后续依赖链，点击可以打开原任务详情。管理员可分页搜索候选任务，选择前置任务、填写原因、修改原因或解除依赖。

团队任务列表显示等待数量。依赖详情在写入后、窗口重新聚焦及可见时每 15 秒刷新；前置任务完成后无需手动解除关系。请求包含任务切换与卸载保护，避免旧任务响应覆盖新任务。
