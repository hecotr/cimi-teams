# 裁决与兼容重设计（R1–R35）

输入材料在 `research/` 目录：三份评审报告，合并为 `findings-merged.md`，再经过反方辩论（DeepSeek）。本文是最终裁决，修订文档时只以本文为准。

## 全局规则

- **公共字段不删不改。** 新增的表必须带全部公共字段；已有业务表只允许新增列。
- **bbdc9b0 契约只增不改。** proto 只能用新的字段号；WS 帧和 JSON 只能新增可选字段或枚举值。
- **已确认决策不推翻。** 需要例外时，写明适用范围和退出条件。
- **以下文档是权威来源**，其他文档只引用，不再重复定义：WS 帧协议看 phase1-api §17；表结构看 phase1-db-schema；gRPC 看 worker.proto 和 phase1-api §18。

## 裁决表

“采纳”表示按 findings-merged 的方案执行；“简化”和“改判”以本表写的方案为准。

### IM 通信

| 编号 | 裁决 | 最终方案 |
|---|---|---|
| R1 | 采纳 | imple §8.5、§8.6、§8.11 改成摘要，写明以 api §17 为准。具体要改的：第 1 步改为“ticket 建连 → AUTH_OK”；PUSH 示例改用 `{event, message}` 结构，时间用 ISO +08:00 格式；SEND/SEND_ACK 和临时信号帧标为二期预留；编辑改为 `PUSH{event:"EDITED"}`，二期启用 |
| R2 | 简化 | 不新增 prevSeq。api §7 写明：`nextSeq` 是本次已扫描到的最大 seq（含这一条），客户端下次用 `afterSeq=nextSeq` 继续拉，只在 afterSeq 模式和不带参数时返回；beforeSeq 模式用本页最小的 seq 继续向上翻。示例改成 `nextSeq:1029, hasMore:true, lastSeq:1030` |
| R3 | 采纳 | MCP 的 `read_messages` 输出新增 `nextSeq`，消息项新增 `messageId`。`post_message` 新增可选 `clientMsgId`，没传时服务端用 `turn:{activationId}:{conversationId}:{内容哈希}` 去重。去重命中但会话不同时，返回 409 `COMMON_4092` |
| R4 | 采纳 | 撤回时在同一事务里追加墓碑消息：`type=SYSTEM`，`interaction_mode=ASIDE`，`content={event:"MESSAGE_RECALLED",params:{messageId,seq}}`，占用一个新 seq。`PUSH RECALLED` 保留，只起加速作用 |
| R5 | 采纳 | 所有 STREAM_* 帧新增 `activationId`。SUB_ACK 新增 `activeDrafts:[{draftId,activationId,sender,attempt,lastDeltaSeq}]`。定义快照响应：`{draftId,activationId,attempt,text,lastDeltaSeq,toolCalls,plan,status}`。`deltaSeq` 在每个 draftId 内连续编号，计数器放在 Redis 的 `act:draft:{draftId}:seq` |
| R6 | 采纳 | 新增“终止映射表”：SUCCEEDED 发 STREAM_END；FAILED 和 CANCELLED 发 STREAM_ABORT；YIELDED 有文本时发 END，没有文本时发 ABORT（reason 新增 `YIELDED`）。STREAM_END 的 `message` 允许为 null，新增 `posted` 字段。Worker 宕机时，由对账任务读取草稿快照，落一条 interrupted 消息并发 ABORT。draftId 每个 Activation 新生成一个，attempt 只用于展示，客户端判断“同 draftId 的旧帧”时只看 draftId |
| R7 | 采纳并简化 | CompleteTurn 先做 CAS：`UPDATE mb_activation … WHERE id=? AND status IN (CLAIMED,SUBMITTED,RUNNING,UNKNOWN)`。更新到 0 行就返回已有的 `final_message_id`。`uk_usage_activation` 降为普通索引，去掉“防重”说明，防重改由 CAS 保证。账本新增 `active_exec_ms`，因为 budget 不能跨模块 join；`cached_tokens` 延到二期。api §17 写明 STREAM_END.message 和 PUSH NEW 按 message.id 去重，并共用同一套游标推进规则 |
| R8 | **改判（否决简化）** | `im_message_mention` 新增 `seq bigint`，新增索引 `(conversation_id, target_member_id, seq)`。理由：im_message 是分区表，只按 message_id 回查会扫描所有分区，用时间比较又会和 seq 语义脱节 |
| R9 | 采纳 | 已读游标的规则：发送消息时，把发送者自己的游标推进到 `GREATEST(旧值, 新 seq)`；成员加入时，游标初始化为 `joined_seq`；处理 READ 时取 `LEAST(GREATEST(旧值,上报值), last_seq)`；处理后向本人的其他端推送 UNREAD。imple 里的 `last_delivered_seq` 标为二期预留 |
| R10 | **改判（否决简化）** | `im_message` 新增 `agent_readable boolean not null default true`，写入消息时取当时的快照。理由：worker.proto 已经承诺“跳过不可读区间”，只靠会话级开关无法实现 |
| R11 | 采纳 | imple 改用 MARKDOWN、IMAGE、`history_visibility`，SYSTEM 会话类型标为二期。“EPHEMERAL 帧”改称“临时信号帧”。API 的 Conversation 新增 `historyVisibility`，成员新增 `joinedSeq` |
| R12 | **部分改判** | `im_message_task_link.link_type` 新增枚举值 `CARD`，生成卡片时同事务写一行，不动表结构。理由：反方提出用 jsonb refId 反查，但它在分区表上没有索引，而每次任务变更都要反查一次。`POST /messages:toTask` 改为必须带 Idempotency-Key。源消息撤回后保留 link，source-messages 返回 RECALLED |
| R13 | 采纳 | SUB 的 `lastSeq` 可以省略。省略时只回 SUB_ACK，客户端再用 HTTP 拉最新一页。差距超过 500 时，SYNC 只返回 `truncated:true` |
| R14 | 采纳 | 已归档的会话也能 SUB，SUB_ACK 带 `readOnly:true`。取消归档、团队归档、任务归档时，统一推送 `CONV_UPDATED{fields:["status"]}`。成员重新加入时复用原来那行；如果会话是 SINCE_JOIN，就把 joined_seq 和游标都重置为当前的 last_seq |
| R15 | 采纳 | 预留 `PUSH{event:"EDITED"}`，二期启用，revision 表也放到二期。IM-027 一期的验收范围改成新消息和撤回 |

### Agent 协作链路

| 编号 | 裁决 | 最终方案 |
|---|---|---|
| R16 | 简化 | 领取 SQL 加上 `available_at <= now()`，排序用 `create_time`。没有可领的待办时，不加 token、不占租约、不建 Activation。新增一个 db-scheduler 周期任务 `mailbox-wake-scan`（默认每 1 秒），找出满足 `status=READY AND available_at<=now()` 且没有有效租约的成员会话，为每个会话写一条 outbox `mailbox.ready`。这一个机制就覆盖了防抖、退避、释放、对账退回、并发拒绝几种情况。proto 不加 `next_available_at`。团队并发达到上限时返回 `RESOURCE_EXHAUSTED/MB_4291`，之后由扫描任务重新唤醒 |
| R17 | 简化 | 不新建 ctl 表。①跨实例路由：用 Redis 频道 `ctl:worker:{workerId}`，持有流的实例订阅它，再推给 Worker。②持久兜底：权限结果由 Worker 在等待期间每 15 秒调用一次 `GetPermissionDecision`，到 expires_at 时再补查一次；取消由 `ReportAlive` 响应里已有的 `activation_ids_to_abort` 兜底；撤权靠凭证校验当场生效。③proto 不改 |
| R18 | 采纳 | 统一的 fencing 校验条件：`mb_lease.activation_id=req.activation_id AND fencing_token=req.fencing_token AND holder_worker_id IS NOT NULL`，RenewLease 还要求 `expires_at>=now()`。AckBatch、ReleaseLease 和对账接管时，token 都加 1，并清空持有者。phase1-api §18.1 的方法清单补齐 4 个方法。imple 459 行的 `lease_version` 改为 `fencing_token` |
| R19 | 采纳 | `mb_activation.status` 新增 `YIELDED`。db §10.3 增加一张状态映射说明：design 里的 Pending 对应待办处于 READY，WaitingCapacity 对应 MB_4291，FAILED_RETRYABLE 对应 FAILED 加 retryable=true，WAITING_APPROVAL 由“有 OPEN 状态的权限待办”推导。CLAIMED 由 Java 写入，从 SUBMITTED 开始由 Worker 写入。`consumed_seq` 只在 SUCCEEDED 或 YIELDED 时推进 |
| R20 | 采纳 | 对账改用 ReportAlive 判定，新增配置 `worker.alive.interval_seconds`（默认 10）。租约过期且 Worker 失联，或者 running 列表里没有这个 Activation：标记为 FAILED+retryable，token 加 1，待办的 attempt 加 1 并退避后退回 READY，然后按 R6 发 ABORT。租约过期但 Worker 还活着：把该 Activation 放进 abort 列表。`request_id` 只用于追踪 |
| R21 | 采纳 | Activation 进入终态时，同一事务把它的 OPEN 权限待办作废，`void_reason='ACTIVATION_ENDED'`，对应决定的 source 记为新增值 `VOIDED`。对已作废的待办执行 :decide 返回 `TODO_4221`。proto 新增 `RequestPermissionRequest.rule_pattern_hint = 8`，`agt_permission_decision` 新增列 `pattern_hint varchar(512)` |
| R22 | **改判（否决反方的反转方案）** | 反方提议“等待审批时结束 Turn、释放租约”，但 opencode 走 stdio 协议，工具审批发生在 Turn 内部，必须保持进程在线才能等（ACP §5 原文）。所以采用原方案并写成显式例外，与 3.4 兼容：design 3.4 补一条注释，说明 3.4 约束的是 Teams 层面的等待（依赖、事件、待办），**Turn 内的工具审批是 Harness 层面的等待**。一期这种等待期间继续持有租约，以保证串行；但**不计入** `maxConcurrentTurnsPerTeam`，所以不占团队执行槽位，只计入 Worker 的物理进程上限。接入 CimiHarness 的 YIELD_SUSPEND 之后，回到 3.4 的原始语义。不新增配置键 |
| R23 | 简化 | 不新增表。`GET /activations/{id}` 改为：timeline 由 mb_activation 的几个时间戳组成；toolCalls 取自 AGENT_OUTPUT.content，加上 agt_permission_decision；完整的逐事件进度只在 Redis 里保留 10 分钟，文档写明这一点。两张明细表放到二期 |
| R24 | 采纳 | `sess_member_session` 新增列 `credential_worker_id varchar(128)`。ClaimBatch 发现持有者变了，就作废旧凭证。MCP 鉴权增加条件：`mb_lease.holder_worker_id = credential_worker_id`。§18.4 改为“新进程或持有者变化时签发” |
| R25 | 简化 | `mb_activation` 新增列 `chain_depth int not null default 0`，取本批待办深度的最大值。深度规则：Agent 通过 MCP 发起的动作，产生的待办深度是 activation.chain_depth+1；真人触发为 0；系统超时触发时继承来源的深度。chainDepth 只放在进程内的领域事件 record 里，Kafka 信封不改 |
| R26 | 简化 | LEADER_DEFAULT 规则限定 `sender_type=HUMAN`，不新增配置键 |
| R27 | 简化 | 不新建围栏存储。用户调用 :cancel、暂停任务或暂停成员时：①同一事务把该会话里 `chain_depth>0` 的 READY 待办置为 CANCELLED；②已经在跑的 Turn 通过 ControlService 取消；③Router 和 Guard 发现任务处于 paused 或已取消，就拒绝链式唤醒，并记一条 gd_guard_event。恢复操作本身就是解除 |
| R28 | 采纳 | 一期的 FAST_ASK 按 NORMAL 处理，`rule_code=FAST_ASK_DEGRADED`。`causation_type` 新增 `FAST_PATH`，`sender_type` 预留 `ASSISTANT`，Router 对这类消息固定走 NONE |

### 横切

| 编号 | 裁决 | 最终方案 |
|---|---|---|
| R29 | 采纳 | `/me/todos?status=OPEN\|DECIDED\|EXPIRED\|VOIDED` |
| R30 | 采纳 | features §20 按 DB 对齐。Human Todo：`OPEN→DECIDED/EXPIRED/VOIDED`，ANSWERED 是一种 decision，升级由 escalated_at 表示。Mailbox Item 增加 FAILED，FAILED_RETRYABLE 注明是 ack 结果而不是状态。Activation 去掉 PENDING，加上 YIELDED。Artifact Version：`PUBLISHED→ACCEPTED/REJECTED`。Team Version：没有 status 列，confirmed_at 非空即已确认 |
| R31 | 采纳 | imple §10.2 和第 9 章的表名、列名、RPC 名对齐 DB 和 proto，9.1 主链路补上 StreamProgress 和 CompleteTurn |
| R32 | 采纳（例外） | 在 db §0.2 写明：`shedlock`、`scheduled_tasks`、`event_publication` 是**框架自有表**，表结构由框架规定（event_publication.id 必须是 uuid），业务代码不直接读写，所以不套用公共字段，也不参与逻辑删除和审计。这不算删减：这三张表本来就没有公共字段，所有业务表和平台表的公共字段都保持不变。event_publication 补登记为 §17.6 |
| R33 | 采纳 | imple §5.1 的包树补上 project 和 agent |
| R34 | 采纳 | mailbox-ready.schema.json 里的 ID 字段加上 `pattern ^[0-9a-f]{32}$` |
| R35 | 采纳 | “表名前缀即模块名”改成“模块短码前缀”，并在 §1 加一张短码对照 |

## 契约变更汇总（全部为新增）

- **proto**：`RequestPermissionRequest.rule_pattern_hint = 8`。
- **WS**：
  - STREAM_* 新增 activationId。
  - SUB_ACK 新增 activeDrafts 和 readOnly。
  - SUB 的 lastSeq 允许省略。
  - SYNC 新增 truncated。
  - STREAM_END 的 message 允许为 null，新增 posted。
  - STREAM_ABORT 的 reason 新增 YIELDED。
  - 预留 PUSH EDITED。
- **MCP**：read_messages 新增 nextSeq 和 messageId；post_message 新增 clientMsgId。
- **DB 新增列**：
  - `im_message_mention.seq`
  - `im_message.agent_readable`
  - `bg_usage_ledger.active_exec_ms`
  - `agt_permission_decision.pattern_hint`
  - `sess_member_session.credential_worker_id`
  - `mb_activation.chain_depth`
- **DB 新增枚举值**：
  - mb_activation.status 新增 YIELDED
  - link_type 新增 CARD
  - causation_type 新增 FAST_PATH
  - sender_type 新增 ASSISTANT
  - permission source 新增 VOIDED
- **DB 索引调整**：uk_usage_activation 降为普通索引。
- **新增错误码**：MB_4291、TODO_4221。
- **新增配置**：`mailbox.wake_scan.interval_ms`、`worker.alive.interval_seconds`。
- **新增定时任务**：`mailbox-wake-scan`。
- **不新增表。**
