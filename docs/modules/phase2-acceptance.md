# 二期 Java 接口与验收记录

## 升级顺序

1. 在备份副本上执行 Flyway 到 V46，确认 V35 进度历史与 V44 事件触发器。V44 只记录升级后的新动态。API 路径以下均省略 `/api/v1`。
2. 按 [Pack 接入说明](integration.md) 核对项目、导入成员、确认并启用团队版本。存量项目也需启用。确认回调签名、重试和补查游标。
3. 启用 SCHEDULER 实例，验证唤醒、撤权、租约回收和无进展告警。部署按新协议生成的 Worker 客户端，旧版不会上报进程或执行停止命令。
4. 在目标环境执行下表列出的外部验收。预发记录、试点数据和上线审批应单独归档。

## 使用说明

| 范围 | 接口与行为 |
|---|---|
| IM | 已订阅会话后发送 DELIVERED 帧，data 含 conversationId 与 seq。游标只前进，不能越过最新消息。重连 SUB 可设 resumeDelivered=true，显式 lastSeq 优先。SUB_ACK 含 lastDeliveredSeq。该游标与已读游标独立。 |
| 团队 | POST `/teams/{id}:unarchive?version=` 仅恢复随团队归档的会话。POST `/teams/{id}:transfer-owner?userId=&version=` 将原 Owner 调整为 ADMIN。GET `/teams/{id}/versions:compare?from=&to=` 比较版本。Agent 停用会暂停关联成员并提醒负责人，重新启用后由团队复核恢复。 |
| 工作台 | GET `/teams/{id}/events` 仅供活跃成员查看。GET `/teams/events/catalog` 列出 task.activity、file.changed。GET `/teams/{id}/decisions` 仅返回当前会话权限与历史范围内的最近 200 个决策引用。任务订阅见 GET `/tasks/{id}/review-subscriptions`。 |
| 任务 | GET 或 PUT `/tasks/{id}/labels`，写入携带 version 查询参数和字符串数组。POST `/tasks/{id}:move?parentId=&version=` 仅允许同根、无环移动。POST `/tasks/{id}:reopen?version=` 重新进入 READY 并增加轮次。 |
| 试运行 | 团队 Owner 调用 POST `/teams/{team}/agents/{member}/trials`，带 Idempotency-Key 头和 `{"instruction":"检查配置并报告结果"}`。创建独立低优先级任务并唤醒成员，消耗真实预算，沿用团队授权。按任务定位团队 activations，使用 GET `/activations/{id}/stream-snapshot` 与 GET `/activations/{id}` 查询输出及工具记录。 |
| 进展 | 默认每 60 秒扫描 READY 和 IN_PROGRESS 任务。任务、产物、工作区文件、决策最近更新之后累计三次成功执行，生成负责人待办。按任务版本去重，有未决提醒时不重复创建。此规则无法判断纯文字讨论质量。 |

以下管理接口要求 SUPER_ADMIN。

| 范围 | 接口与行为 |
|---|---|
| 管理 | GET `/admin/teams`、`/admin/grants`、`/admin/tasks/{id}`。POST `/admin/grants/{TEAM或DELEGATION}/{id}:revoke?teamId=&reason=`。POST `/admin/tasks/{id}/{PAUSE或CANCEL}?version=&reason=`。 |
| 干预 | POST `/admin/tasks/{id}/interventions?reason=` 申请解除阻塞或恢复暂停。GET `/admin/interventions` 查询待审记录。另一名管理员 POST `/admin/interventions/{id}?decision=APPROVE&note=`，也可 REJECT。批准时按申请版本执行任务状态机，过时申请可驳回。 |
| 预算 | GET、PUT `/admin/quota`。提交 globalTokens、defaultTeamTokens 和当前 version。两项额度均为累计输入加输出，null 表示关闭该项。团队单独额度优先于默认额度，仍受全局限制。 |
| 对账 | POST `/ops/reconcile` 立即扫描，自动周期默认 30 秒。每批至多 100 条，跳过锁定记录。GET `/ops/dead-letters` 查询 Kafka 死信，POST `/ops/dead-letters/{id}:resolve` 提交 `{"resolutionStatus":"REPLAYED"}`。确认发送后再改状态，跨系统崩溃可能重复，消费方需幂等。Pack 回调另有独立队列。 |
| 进程 | GET `/ops/processes` 查询 Worker 最后上报的会话、空闲秒数和时间。POST `/ops/processes/{id}:stop?reason=` 请求结束。ReportAlive 按 Worker 和执行记录关联进程，使用每次启动唯一的实例 ID。未确认时显示 stopping，收到 stopped 才移出。上报时间过旧不能推断进程仍在线。 |
| 试点 | PUT `/ops/pilot/samples` 写入样本，按场景、路线和 sampleKey 提交递增 revision。GET `/ops/pilot/export` 下载 JSON。分组区分计划驳回与成本口径，费用含失败与返工。分母为零时指标为空。 |

以下为演示输入，请勿混入真实试点。

```json
{"scenario":"DEVELOPMENT","route":"TEAMS","sampleKey":"demo-01","revision":1,"plannedRejection":false,"conditions":"同一需求","differences":"","receivedAt":"2026-12-10T01:00:00Z","acceptedAt":"2026-12-10T03:00:00Z","outcome":"ACCEPTED","firstPassed":true,"coordinationMinutes":10,"waitingMinutes":15,"reviewMinutes":20,"totalCost":12.5,"costBasis":"CNY"}
```

## 验收证据边界

对照 [设计 §21.1](../architecture/design.md) 和 [交付计划 §3.3](../architecture/java/java-delivery-plan.md)。下表中的序号指 teams-it 的 Phase1EndToEndSmokeIT 测试顺序，表示相关本地证据。整行通过仍需右栏结果。

| 设计用例 | 已有 Java 侧证据 | 仍需验证 |
|---|---|---|
| V01–V04 | 1、4、6、22–23，建队、执行上下文、版本快照 | 真实 Harness 进程数、跨轮复用和双任务隔离 |
| V05–V08 | 2、4、21、24，会话权限、路由和圆桌 | 双模式真实路由、忙时十条消息合批及快速查询 |
| V09–V11 | 3、7–8、16–19，依赖、验收和订阅 | Worker 等待释放、触发后恢复 |
| V12–V17 | 4–5、8–10、17、19、25、29，审批回滚、晚订阅补发、故障回收、门禁、并发与重放 | 跨实例订阅时序、动态安全规则、真实重启、乱序和 Gateway 丢响应演练 |
| V18–V22 | 12–13、26，授权范围、撤销与会话隔离 | 真实连接器逐调用鉴权、撤权 5 秒上限和各发布渠道复核 |
| V23–V25 | 4、16，产物版本与独立验收 | 跨节点 Workspace 回收和并发写冲突 |
| V26–V29 | 11、24、35，预算、协作停止和无进展待办 | 递归、跨团队公平、快慢路径压测、长历史质量评测 |
| V30–V34 | 14–15、29、33，Pack 委托重试、状态隔离、强制控制 | 真实 Pack 事件与全链路 Trace、滚动升级和 Pod 故障 |
| V35–V38 | 3、14、16–17、27，消息交办、返工、按版本去重和待办转交 | 多任务受众、群与 Pack 同时决定、返工实际执行 |
| V39–V40 | 13、24、26、35，撤权隔离、圆桌停止和人工提醒 | 在途结果复核、专家争议裁决与恢复 |

另见 30–34 的样本导出、团队恢复、任务维护、双人审批和 Agent 状态同步。测试中的角色、样本和 Worker 反馈由测试构造。真实联调需记录环境版本、样本 ID、关联 Trace、操作人、判定和异常。上线前另需核对审计覆盖、预发连续七天无 P0、真实对照报告及业务批准。

## V46 上线前核验

### 权限与审批

- GET `/admin/audit-logs` 限 AUDITOR 或 SUPER_ADMIN。系统配置 `/admin/configs` 的列表、详情和写入均限 SUPER_ADMIN。升级前检查运维账号角色。
- 权限决策与真人待办使用同一个待办 ID。V46 仅修复同一执行、同一决策下唯一匹配且新旧 ID 没有冲突的旧记录，同步更新同一成员会话的记住规则引用。存在多条历史待办时，先核对审批证据，保留旧记录和原有决定。
- Worker 应为同一调用重试复用相同 toolCallId、工具类型及参数摘要。摘要在 Worker 端脱敏，最长 2000 字符。复用调用 ID 并更改参数会返回冲突。权限状态查询同时验证租约和执行归属。
- 团队并发统计从数据库排除正在等待权限审批的执行。事务提交后才向 Worker 推送审批结果。断线后通过原待办 ID 查询。实际跨节点切换、重启和断线恢复仍需联调。
- 新增或恢复订阅时会核对当前待审轮次和待验证版本，并按成员去重。取消订阅不会撤销此前已派发的工作。

### 只读审计对账

在升级后的数据库一致性快照中执行 [phase2-audit-check.sql](../../cimiteam-controller/teams-it/src/test/resources/phase2-audit-check.sql)。查询只返回类别、样本数和异常数，包含历史记录。samples 为零代表该场景没有证据。anomalies 大于零需核对缺失、重复、处理人不一致或待办关联错误，禁止补造历史审计。

该查询覆盖消息撤回、审批决定、工具权限、团队资源授权与撤销、个人委托与撤销和权限待办关联。另按演练任务 ID、操作人和时间窗口检查 admin.PAUSE、admin.CANCEL、intervention.REQUEST、intervention.APPROVE 或 intervention.REJECT。检查回滚没有留下成功记录。对账通过仍需业务方核对真实操作和日志留存。

### 预发放行证据

| 项目 | 应归档的证据 | 当前状态 |
|---|---|---|
| 构建与迁移 | 候选版本、镜像摘要、历史库迁移结果、回退演练 | 本地新库验证，缺目标环境记录 |
| 真实联调 | Pack、Worker、Agent Hub、AI Gateway、连接器与管理端的版本、关联 ID 和结果 | 未提供环境 |
| V01–V40 | 各场景输入、预期、实际、Trace、执行日期、缺陷与复测 | 仅有上表本地证据 |
| 撤权与审计 | 撤权发起至所有节点拒绝的耗时、会话隔离、审计对账和操作核验 | 单实例测试，缺跨节点数据 |
| 连续试点 | 连续七日的起止时间、可用性、P0 记录、真实场景对照报告 | 未取得记录 |
| 上线决定 | 业务与运维审批、回退负责人、批准的发布版本 | 未取得批准 |
