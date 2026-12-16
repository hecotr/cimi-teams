# 评审说明：Cimi Teams 整体方案二次评审

## 目标

找出整套设计中互相矛盾、有缺口、或者无法按文档落地的地方，并为每一处给出兼容的修正方案。IM 通信部分以 `feat/im-agent-contract` 分支提交 `bbdc9b0`（2026-12-07，QingRex）的 IM/Agent 契约为基线，该提交已经合入当前分支。

## 评审范围（仓库根目录为 /Users/wyf/3_code/cxmt/cimi-teams）

- `docs/architecture/design.md`：总体设计，产品与协作层
- `docs/architecture/backend-implementation.md`：跨语言分层与契约
- `docs/architecture/java/backend-java-imple.md`：Java 技术架构。工作区里有一处尚未提交的修改，内容是 Java 17 和 4.6 并发模型，已经确认
- `docs/architecture/java/backend-java-features.md`：功能清单
- `docs/architecture/java/phase1-api.md`：一期对外接口，包括 REST、WS 帧、gRPC 说明
- `docs/architecture/java/phase1-db-schema.md`：一期表结构
- `docs/architecture/java/agent-access-opencode-acp.md`：opencode 通过 ACP 接入
- `docs/architecture/java/java-delivery-plan.md`：分期排期
- `contracts/proto/cimi/teams/worker/v1/worker.proto`、`contracts/events/mailbox-ready.schema.json`
- `cimiteam-controller/`：已经搭好的 Java 骨架，包括 Flyway V1、模块包和配置

查看 IM 契约改了什么，可以运行 `git show bbdc9b0 -- <file>`。

## 硬约束

1. **公共字段不能删减。** 每张表都必须有 `id varchar(64)`、`is_delete int2`、`create_by varchar(32)`、`create_time timestamp`、`update_by varchar(32)`、`update_time timestamp`。修正方案可以新增字段，但不能删除或改动这几个字段。
2. 修正方案必须兼容。已经确认（标注【已确认】）的决策，以及 bbdc9b0 中的契约字段编号和语义不能推翻。确实需要变更时，只能新增字段或版本，或者明确写出迁移方式。
3. 已确认的基线：Java 17、Spring Boot 4.x、PostgreSQL 16+、Kafka、不做多租户、ID 用 32 位无横线 UUID、Fast/Slow Path 双路径（design.md 5.3）。

## 发现必须有证据

每条发现都必须附上你实际运行过的命令，例如 `grep -n` 或 `sed -n 'a,bp'`，以及命令的输出原文。输出要能证明问题：两处原文互相矛盾，或者某个流程需要的字段、接口、表在文档中不存在。没有运行过、拿不出证据的不要报。纯措辞、风格、排版问题不要报。

## 每条发现的输出格式

```
### F<n>：<一句话标题>
- 严重度：blocker（会导致实现错误或无法联调）/ major（会导致返工）/ minor
- 涉及：<file:line>, <file:line>
- 证据：<命令> → <输出原文>
- 为什么是问题：<哪个流程或约束会因此失败>
- 兼容修正：<具体改哪个文档的哪一节，改成什么；需要新增的字段、帧或表；为什么不破坏已有契约和公共字段>
```

只读评审，不要修改任何文件。最后给出发现总数和 blocker 数量。
