# Pack 本地联调接口（V23）

当前接口使用 Teams 登录身份，要求项目管理员且为团队活跃成员。项目 externalRef 必须与 packProject 一致。此约定供本地验证，尚未与 Pack 确认正式身份、字段或回调协议。

基础路径为 `/api/v1/pack/delegations`。

| 请求 | 用途 |
|---|---|
| POST 基础路径 | 请求体包括 packProject、businessTaskId、delegationId、teamId、title。返回 id、taskId、sessionId、definitionVersionId |
| GET /{id} | 查询任务状态、taskVersion、业务决定和返工关联 |
| POST /{id}/control/{action}?version=1&reason=说明 | PAUSE、RESUME 或 CANCEL，版本取查询返回值 |
| GET /{id}/events?after=0 | 按委托内递增序号补查，每次最多 100 条，使用最后一条 sequence 继续 |
| POST /{id}/decisions | 请求体包括 decisionId、versionId、accepted、reason，驳回必须说明原因 |

同一 Pack 项目中的 delegationId 重放返回原关联。重用相同 ID 改写任务内容会被拒绝。业务验收要求根任务已完成、产物属于该委托且内部验收已通过。业务驳回创建独立返工任务，原任务和产物不回写。重复相同决定返回原 reworkId。不同决定不能覆盖已落库决定。

事件补查包含受理、根任务状态、根任务待办、产物发布与业务决定。当前未实现签名 Webhook 投递、回调重试或按影响项自动复用验收证据。
