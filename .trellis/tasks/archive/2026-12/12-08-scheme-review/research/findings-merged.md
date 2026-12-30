# 合并后的评审发现（三方评审 39 条，去重后 35 条）

来源：A 是 IM 视角（Opus），B 是 Agent 协作链路视角（Opus），C 是横切一致性视角（DeepSeek）。C 的原文见 `findings-C-crosscut-deepseek.md`。下面每条都给出原评审的编号和证据位置，方便复核。行号以当前工作区为准。

## IM 通信

- **R1 blocker（A-F1）**：WS 帧协议在 imple §8.5/§8.6（547、568、577、580、644 行）和 api §17（680、699、701、713、714 行）之间有六处冲突：
  - 认证：imple 用 AUTH 帧，api 用 URL 里的 ticket。
  - 发送帧：imple 有 SEND/SEND_ACK，api 一期没有。
  - 临时信号：imple 是 EPHEMERAL，api 是 TYPING（二期）。
  - PUSH 结构：imple 是平铺的 msgId 加毫秒 ts，api 是 `{event, message}` 加 ISO 时间。
  - 编辑事件：imple 用 `type=EDITED`，api 没有这个 event。
  - 帧覆盖：imple 漏了 SUB_ACK、STREAM_*、UNREAD 等九种帧。

  修正：imple §8.6 改成摘要，并写明以 api §17 为准。
- **R2 blocker（A-F2）**：`nextSeq` 的语义没有定义（api 357、360、712 行）。示例里 `nextSeq == lastSeq == 1030` 却 `hasMore=true`。用 beforeSeq 倒序拉取时 nextSeq 指什么也没定义。修正：nextSeq 定义为已扫描到的最大 seq（含）；beforeSeq 模式新增 prevSeq；更正示例。
- **R3 major（A-F3）**：MCP 的 `read_messages` 没有 nextSeq 和 messageId，`post_message` 没有 clientMsgId（api 1127、1128 行）；发送去重的唯一键不含会话（db 601–613 行）。修正：补上这些字段；clientMsgId 缺省时由服务端用 activationId、conversationId、内容哈希做幂等；跨会话命中时返回 409。
- **R4 major（A-F4）**：撤回不推进 seq，断线补齐拿不到撤回事件，与 imple 589 行“事实通道最终必达”矛盾。修正：撤回时同事务追加一条 SYSTEM/ASIDE 墓碑消息（`MESSAGE_RECALLED`），它占用一个新 seq。
- **R5 blocker（A-F5 + B-F8 的 deltaSeq 部分）**：晚加入或重连的客户端无法发现正在生成的草稿：快照接口按 activationId 寻址，但 DELTA 帧只带 draftId；SUB_ACK 没有返回进行中的草稿；快照响应结构未定义；deltaSeq 的编号方式未定义；实例切换后 deltaSeq 可能回退。修正：STREAM_* 帧补 activationId；SUB_ACK 补 activeDrafts；定义快照响应结构；deltaSeq 由 Java 在每个 `(draftId, attempt)` 内连续编号，计数放在 Redis。
- **R6 major（A-F6 + B-F8）**：流式草稿的终止没有闭环。Worker 崩溃时没人负责发 STREAM_ABORT；YIELDED 不知道映射到 END 还是 ABORT；`auto_post_output=false` 时 STREAM_END 必须带 message 的要求无法满足；draftId 和 attempt 在三张表里各有含义，“同 draftId 且小于等于 attempt 就丢弃”的规则实际不会生效。修正：新增终止映射表；对账任务负责发 ABORT；STREAM_END 的 message 允许为 null，并新增 posted 字段；draftId 每个 Activation 新生成一个，attempt 只用于展示。
- **R7 major（A-F7 + B-F14）**：CompleteTurn 不幂等，重试会重复写 AGENT_OUTPUT。`uk_usage_activation` 含 create_time，在分区表上起不到防重作用（db 1143 行）。STREAM_END 和 PUSH NEW 之间的去重规则没写。账本只有总耗时。修正：对 `mb_activation` 做 CAS（状态是非终态才更新），已有 final_message_id 就直接返回；STREAM_END 和 PUSH NEW 按 message.id 加 seq 去重；账本新增 active_exec_ms、wait_duration_ms、cached_tokens。
- **R8 major（A-F8）**：`im_message_mention` 没有 seq，“@我”的未读数算不出来。修正：新增 seq、message_create_time 两列和对应索引。
- **R9 major（A-F9）**：
  - 未读数会把自己发的消息算进去。
  - 新成员的游标从 0 开始，一加入就显示 99+。
  - READ 上报会让游标回退。
  - imple 里写的 last_delivered_seq 在 DB 中不存在。

  修正：用 GREATEST/LEAST 规则推进游标；成员加入时游标初始化为 joined_seq；处理 READ 后向本人的其他端推送 UNREAD。
- **R10 major（A-F10）**：`agents_can_read` 是会话级开关，切换后会追溯影响历史消息。修正：im_message 新增 `agent_readable`，写入消息时取快照。
- **R11 minor（A-F11）**：枚举命名不一致：RICH 与 MARKDOWN、SYSTEM 会话类型、`history_visible_from` 与 `history_visibility`；EPHEMERAL 这个词在帧和 visibility_scope 两处撞名。修正：imple 按 DB 对齐，API 的 Conversation 对象补 historyVisibility 和 joinedSeq。
- **R12 major（A-F12）**：消息转任务后，从任务找不到对应的卡片消息；toTask 不强制幂等；源消息撤回后怎么处理没有定义。修正：link_type 新增 CARD；toTask 必须带 Idempotency-Key；撤回后保留 link。
- **R13 major（A-F13）**：新设备订阅时 lastSeq 为 0，会被推送全量补齐。修正：lastSeq 允许省略，此时只返回 SUB_ACK；差距过大时 SYNC 返回 `truncated` 标记。
- **R14 minor（A-F14）**：KICK、归档、重新加入的边界没有定义。修正：明确各自规则，统一推送 CONV_UPDATED。
- **R15 minor（A-F15）**：编辑消息是 P0 推送能力的一部分，但一期没有预留帧和字段。修正：预留 `PUSH{event:"EDITED"}`；二期新增 im_message_revision 表；IM-027 的验收范围改成只含新消息和撤回。

## Agent 协作链路

- **R16 blocker（B-F1）**：Mailbox 唤醒会永久丢失。防抖期间的 available_at、退避、ReleaseLease、对账退回、并发拒绝，这些情况都没人再发 mailbox.ready；领到空批次也会给 token 加 1 并占住租约（db 719、737 行，imple 696 行）。修正：领取 SQL 加 `available_at <= now()`；空批次不占租约；新增 db-scheduler 任务 `mailbox-delayed-wake`；proto 新增 `next_available_at`；并发拒绝返回 MB_4291，团队有 Activation 结束时补发唤醒。
- **R17 blocker（B-F2）**：WatchControls 的流只连在单个实例上，控制命令既不持久化，也不跨实例路由，审批结果可能永远送不到。修正：新增 `ctl_control_command` 表（带全部公共字段）；按 Redis 频道 `ctl:worker:{id}` 路由；建流时补推未 ACK 的命令；proto 补 fencing_token 和 created_at；Worker 到期时主动补查。
- **R18 blocker（B-F3）**：fencing 只在领取时加 1，对账和释放都不加，所以旧 Worker 迟到的写入会被接受。“过期”和“旧 token”两种判定口径不一致；校验方法清单缺 4 个；imple 459 行的 lease_version 在其他地方不存在。修正：统一校验条件；释放、Ack、对账时 token 都加 1；补全方法清单。
- **R19 major（B-F4 + C-F3 + C-F2 的 Activation 部分）**：Activation 状态在 design（Pending、WaitingCapacity）、proto（YIELDED）、DB、WS（WAITING_APPROVAL）、ACP（FAILED_RETRYABLE）几处各不相同。修正：DB 枚举新增 YIELDED，再加一张映射表说明各处取值的对应关系；consumed_seq 只在 SUCCEEDED 或 YIELDED 时推进。
- **R20 major（B-F5）**：对账依赖“向 Harness 查询 requestId”，但契约里没有这个接口。修正：改成依据 ReportAlive 判定，并新增 `worker.alive.interval_seconds` 配置。
- **R21 major（B-F6）**：权限待办没有和 Activation 绑定，Activation 结束后旧待办还能被审批；ALLOW_ALWAYS 规则缺少可用的 pattern。修正：Activation 进入终态时同事务作废它的待办（`ACTIVATION_ENDED`）；proto 新增 `rule_pattern_hint = 8`，DB 新增 `pattern_hint` 列。
- **R22 major（B-F7）**：等待审批期间占用并发额度，与 design 3.4【已确认】“等待不占执行槽位”冲突。修正：作为一期例外，等待审批的 Activation 不计入 maxConcurrentTurnsPerTeam，但仍持有租约。
- **R23 major（B-F9）**：`GET /activations/{id}` 要返回的 timeline 和 toolCalls 只存在 Redis 里，10 分钟后就没了。修正：新增 mb_activation_tool_call、mb_activation_status_log 两张表（带公共字段）。
- **R24 major（B-F10）**：MCP 凭证只绑定成员会话，旧进程可以借新租约写入。修正：sess_member_session 新增 `credential_worker_id`；持有者变化时作废旧凭证。
- **R25 major（B-F11）**：chain_depth 只在消息路径上定义了，任务类唤醒和批次深度都没有定义，可以绕过 maxChainDepth。修正：mb_activation 新增 chain_depth 列；明确深度规则；事件信封新增 chainDepth。
- **R26 major（B-F12）**：LEADER_DEFAULT 规则对每条 Agent 输出都会唤醒 Leader。修正：规则限定 `sender_type=HUMAN`，新增 `leaderDefaultForAgentMessages:false` 配置键。
- **R27 major（B-F13）**：No-New-Hops 围栏没有存储、没有解除条件，也没说怎么处理已经入队的待办。修正：sess_team_session 新增围栏相关列，立围栏时同事务取消已入队的待办，新增 HUMAN_FENCE 规则和 lift-fence 接口。
- **R28 minor（B-F16 + A-F11 的补充）**：一期 FAST_ASK 怎么处理没有规定；Fast 答复的身份没有定义。修正：FAST_ASK 降级为 NORMAL 处理；causation_type 新增 FAST_PATH；sender_type 预留 ASSISTANT。

## 横切

- **R29 major（C-F1）**：`/me/todos?status=OPEN|DONE` 和 DB 的 DECIDED 不一致。
- **R30 blocker（C-F2）**：features §20 状态机汇总与 DB 有 5 处冲突。
- **R31 major（C-F4 + B-F15）**：imple §10.2 和第 9 章里的表名、列名、RPC 名都与 DB 和 proto 对不上，9.1 主链路缺 CompleteTurn 和 StreamProgress。
- **R32 major（C-F5）**：shedlock 和 scheduled_tasks 没有公共字段；V1 中的 event_publication 在 schema 文档里没有登记（它是 uuid 主键、timestamptz）。这一条和“公共字段不能删减”这个硬约束有关，需要辩论。
- **R33 minor（C-F6）**：imple §5.1 的包树缺 project 和 agent。
- **R34 minor（C-F7）**：事件 Schema 里的 ID 字段没有 pattern 约束。
- **R35 minor（C-F8）**：“表名前缀即模块名”的说法与实际不符，实际用的是短码。
