# 评审 C：横切一致性（DeepSeek V4 Pro）

共 8 条发现，其中 1 条 blocker。证据命令和输出原文保存在委托线程里。下面是摘要。

- **F1（major）**：`/me/todos?status=OPEN|DONE`（phase1-api.md:458）和 DB 中 `ap_human_todo.status` 的取值 `OPEN/DECIDED/EXPIRED/VOIDED`（phase1-db-schema.md:935）不一致；API 自己的 `TODO_CHANGED` 帧用的是 DECIDED。修正：API 改为 `OPEN|DECIDED|EXPIRED|VOIDED`。
- **F2（blocker）**：backend-java-features.md §20 状态机汇总（703–710 行）与 DB 不一致，涉及 5 处：
  - Human Todo 多出 ANSWERED、ESCALATED
  - Mailbox Item 用了 FAILED_RETRYABLE，缺少 FAILED
  - Activation 多出 PENDING
  - Artifact Version 多出 DRAFT、DELIVERED
  - Team Version 在 DB 中没有 status 字段

  修正：§20 按 DB 对齐。
- **F3（major）**：proto 的 `outcome` 取值包含 YIELDED（worker.proto:318），但 `mb_activation.status` 没有这个值（phase1-db-schema.md:755）。修正：DB 枚举追加 YIELDED。
- **F4（major）**：backend-java-imple.md §10.2（756–774 行）的表名和字段名与 schema 多处不一致：
  - `appr_human_todo` 应为 `ap_human_todo`
  - `mb_activation_projection` 应为 `mb_activation`
  - `harness_session_id` 应为 `provider_session_id`
  - `def_definition_version` 应为 `def_collab_definition_version`
  - schema 中不存在的 stage_id、model_version 等字段仍残留

  修正：按 schema 重写 §10.2。
- **F5（major）**：shedlock、scheduled_tasks 两张表没有公共字段；骨架 V1 建了 `event_publication`（uuid 主键、timestamptz），但 schema 中没有登记这张表。修正：§0.2 和 §17 增加“第三方框架自有表”例外，并把 event_publication 登记进去。
- **F6（minor）**：backend-java-imple.md §5.1 的包树缺少 project 和 agent 两个模块。
- **F7（minor）**：mailbox-ready.schema.json 中的 ID 字段只限制了 `minLength:1`。修正：加上 `pattern ^[0-9a-f]{32}$`。
- **F8（minor）**：“表名前缀即模块名”的说法和实际不符，实际前缀是 mb、ap、def 这类短码。修正：措辞改为“模块短码”，并加一张对照表。

检查通过的项目：业务表的公共字段齐全；幂等、乐观锁、Outbox/Inbox 闭环；Java 17 已全部同步。
