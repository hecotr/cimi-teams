# Pack 本地联调接口（V23、V33、V34、V36、V37）

当前接口使用 Teams 登录身份。启用团队和发起委托要求项目管理员且为团队活跃成员。停用仅要求项目管理员。项目 externalRef 必须与 packProject 一致。此约定供本地验证，尚未与 Pack 确认正式身份、字段或回调协议。

**V36 升级后默认关闭所有项目的新委托。** 项目管理员需先确认团队版本，再执行 `POST /api/v1/pack/teams/{teamId}/enable?packProject=PACK01&teamVersionId={versionId}`。授权绑定团队和协作定义版本。成员或版本变更后重新确认并启用。停用调用 `POST /api/v1/pack/teams/{teamId}/disable?packProject=PACK01`。停用限制新委托和新返工，已有委托仍可查。

项目管理员通过 `PUT /api/v1/projects/{id}/pack-members` 提交完整快照 `{"packProject":"PACK01","revision":1,"userIds":["本地IAM用户ID"]}`。版本正整数递增，等版本同内容可重试，冲突返回错误。仅移除先前导入的普通成员，保留本地成员与管理员。

通过 `GET /api/v1/pack/teams?packProject=PACK01` 查询可委托的团队，返回 id、name 和 teamVersionId。仅列出当前用户具有项目管理权限且是活跃成员的启用团队，项目须处于活跃状态并匹配 externalRef。

委托基础路径为 `/api/v1/pack/delegations`。

| 请求 | 用途 |
|---|---|
| POST 基础路径 | 请求体包括 packProject、businessTaskId、delegationId、teamId、title。返回 id、taskId、sessionId、definitionVersionId |
| GET /{id} | 查询任务状态、taskVersion、业务决定、返工关联、任务 API 相对地址 taskUrl 和按发布顺序排列的 artifactVersionIds |
| POST /{id}/messages | 发送文本，传 clientMsgId（最多 64 字符）和 text。按当前用户的成员身份发送至根任务会话，重复请求沿用 IM 幂等规则 |
| POST /{id}/todos/{todoId}/decisions | 处理根任务待办。传 decision，可传 comment、reworkTarget、expectedVersion、rememberInSession、patternHint。审批服务校验处理权限、决定类型及版本，入口固定为 PACK |
| POST /{id}/control/{action}?version=1&reason=说明 | PAUSE、RESUME 或 CANCEL，版本取查询返回值 |
| GET /{id}/events?after=0 | 按委托内递增序号补查，每次最多 100 条，使用最后一条 sequence 继续 |
| POST /{id}/decisions | 请求体包括 decisionId、versionId、accepted、reason，驳回必须说明原因，另可传 affectedVersionIds |

同一 Pack 项目中的 delegationId 重放返回原关联。重用相同 ID 改写任务内容会被拒绝。业务验收要求根任务已完成、产物属于该委托且内部验收已通过。业务驳回创建独立返工任务，原任务和产物不回写。重复相同决定返回原 reworkId。不同决定不能覆盖已落库决定。

事件补查包含受理、根任务状态、根任务待办、产物发布与业务决定。
## 驳回影响范围与证据（V34）

状态中的 `artifactVersionIds` 包含全部已发布版本。`submittedVersionIds` 仅包含根任务提交完成时随本次交付提交、且在本委托发布过的版本。业务决定只能针对交付清单内的版本。历史委托缺少清单时沿用原校验，只允许退回指定版本，不自动复用证据。

驳回以产物版本为单位。`affectedVersionIds` 自动包含被退的 `versionId`，可补充其他受影响的交付版本。顺序和重复值不影响幂等判断。同一决定改变范围返回冲突。业务通过时不可指定影响项。

查询返工委托时，`reworkPlan` 给出原委托 `sourceLinkId`、需复核的 `affectedVersionIds` 和可复用的原始独立验证记录 `reusedVerificationIds`。同一组输入仅考虑最新轮次，要求已通过且全部输入属于本次交付、内部已验收、均未受影响。任一输入被退，整份验证记录都不复用。

计划在驳回时保存，引用的证据仅适用于原输入版本。新版本仍需独立验收。计划不代替返工交付审批，也不直接派发 Worker。

### Worker 返工上下文

沿用现有任务唤醒和领取流程。Worker 调用 `ContextService.GetActivationContext` 时，只有活跃成员所在团队、返工根任务和任务会话都匹配，才返回 `TaskContextSnapshot.rework`（字段 14）。普通任务、子任务和旧协议未提供该字段时，按普通任务处理。

- `source_link_id` 指向原委托，`affected_version_ids` 列出需复核的原产物版本。
- `reused_verifications` 中每项含 `verification_id` 和完整的 `input_version_ids`。仅当输入版本集合完全一致时才可沿用。引用不授予文件读取权限。
- 驳回时保存的计划用于追溯。每次读取上下文时，服务端再次检查原证据。存在更新轮次、版本不再通过验收等情况时，旧证据不再下发。后续新增的验证不会自动加入原计划。

外部 Worker 需从更新后的 [worker.proto](../../contracts/proto/cimi/teams/worker/v1/worker.proto) 生成客户端并消费该字段。

## 状态回推（V33，本地联调约定）

仅 SCHEDULER 角色（含 all）在 `teams.pack.webhook.enabled=true` 时启动。每个实例配置一个项目，以下参数均使用 `teams.pack.webhook.` 前缀。

| 参数 | 约定 |
|---|---|
| project | 必填，精确匹配 packProject。首次启用会投递该项目已有的未投递事件 |
| url | 必填，HTTPS 地址。本地联调允许 HTTP 127.0.0.1 |
| secret | 必填，从部署环境注入共享密钥 |
| max-attempts | 含首次发送，默认 5，上限 100 |
| backoff-base-ms | 首次失败默认等待 1000 毫秒，逐次翻倍，最长 10 分钟 |

每秒扫描一次，每批最多 100 次。POST JSON 包含 eventId、packProject、businessTaskId、delegationId、linkId、sequence、kind、refId。接收方使用密钥的 UTF-8 字节对原始请求体计算 HMAC-SHA256，按常量时间比较请求头 `X-Pack-Signature` 与 `sha256=` 加小写十六进制摘要。按 eventId 幂等处理，持久化后返回 2xx。

同一委托按 sequence 发送。网络异常或非 2xx 触发重试，达到上限后标记 dead_lettered 并放行后续事件。进程中断后，未确认事件在一分钟租约到期后可重新领取。接收方遇到序号缺口可用 events 接口补查。多个实例服务同一项目时须保持地址和密钥一致。

## 团队应用与只读事件订阅（V50，OP-020～022）

团队负责人用登录身份管理应用。每个应用只订阅一个团队，创建后自动接收新的任务状态变化和产物发布事件。此版本使用拉取模式，独立于 Pack 的 Webhook。

| 方法及路径 | 行为 |
| --- | --- |
| POST /api/v1/teams/{teamId}/open-apps | 提交 `{"name":"同步服务"}`，返回 app 与一次性展示的 key |
| GET /api/v1/teams/{teamId}/open-apps | 列出应用 ID、名称和吊销状态 |
| DELETE /api/v1/teams/{teamId}/open-apps/{id} | 永久吊销，重复调用返回 false |
| GET /api/v1/teams/{teamId}/open-apps/{id}/calls | 最近 100 次可识别应用的拉取记录，含时间、结果、游标和返回条数 |

应用密钥使用 32 字节随机数，数据库仅保存 SHA-256 摘要。通过 HTTPS 请求头 `X-Teams-Key` 传入，网关日志应屏蔽该头。密钥仅用于 `GET /api/v1/open/events?after=0`。团队停用时拒绝读取，转让或归档时自动吊销所有应用密钥。签发和吊销写入审计。更换密钥时先创建新应用，从新应用的游标 0 开始消费，确认旧订阅已追平后再吊销旧应用。重叠期间按 eventId 去重。

每次返回最多 100 条，按 sequence 递增。处理成功后将最后一条 sequence 持久化为下次的 after。序号允许跳号，空页保持原游标。重试同一游标可能重复返回数据。没有签发之前的历史回填。

- TASK_STATUS 的 refId 为任务 ID，status 为目标状态。
- ARTIFACT_PUBLISHED 的 refId 为产物版本 ID。不返回路径、文件内容或下载凭证。
- 调用结果 SUCCESS、INVALID、DENIED 分别对应成功、负游标、已识别但无效的授权。缺失和未知密钥返回 401，无法归入应用记录。
- 当前按应用保存事件和调用记录，尚未实施留存清理和调用限流。上线前需要评估容量和调用频率。

## 飞书群聊入站（V51，OP-023）

当前支持单个飞书应用、多个租户和多个群。订阅 2.0 版 im.message.receive_v1，回调使用 HTTPS POST /api/v1/open/feishu/events。服务端配置 teams.feishu.app-id、teams.feishu.encrypt-key 和 teams.feishu.verification-token。密钥与令牌由部署系统注入，任一配置缺失时返回 404。网关需原样传递请求正文和 X-Lark 签名相关请求头，禁止记录凭证与明文消息。

由可信运维核对身份后写入 int_feishu_binding。下列为参数化 SQL 示意，users 将发送人的飞书 open_id 对应到 Teams 用户 ID，agents 将提及对象的 open_id 对应到本团队 Agent 成员 ID。不可使用显示名匹配身份。

```sql
INSERT INTO int_feishu_binding
  (id, app_id, tenant_key, chat_id, team_id, conversation_id, users, agents, create_by)
VALUES
  (:id, :app, :tenant, :chat, :team, :conversation,
   jsonb_build_object(:sender_open_id, :user_id),
   jsonb_build_object(:bot_open_id, :agent_member_id), :operator);
```

- 仅接收加密回调，业务事件校验原始请求签名、五分钟时间窗、令牌及应用 ID。首次 URL 验证允许省略签名，但仍要求加密和有效令牌，只返回 challenge。请求体最大 256 KiB。参见[飞书 SDK 回调分发](https://github.com/larksuite/oapi-sdk-go/blob/v3_main/event/dispatcher/dispatcher.go)和[签名与解密实现](https://github.com/larksuite/oapi-sdk-go/blob/v3_main/event/event.go)。
- 只处理群内真人文本。未知群、未映射身份、机器人消息、无法完整映射的提及均确认接收并忽略。每次发送前复核团队、会话及成员状态。关闭绑定可将 is_delete 设为 1。
- 按应用、租户和消息 ID 去重，回执与 IM 消息同事务写入。复用现有 Router 和 Guard，结构化提及不会绕过唤醒限制。当前不回传 Teams 消息，不同步附件。
