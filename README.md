# Cimi Teams

Cimi Teams 是面向企业的多人、多 Agent 协作能力。团队成员围绕同一任务分工、沟通、共享上下文与产物，并跟踪进度和验收交付。Cimi Teams 管理团队、任务和协作过程，Cimi Harness 提供 Agent 执行能力。

[产品蓝图](docs/product/blueprint.md)把团队协作、业务委托、对外服务、异构执行和团队评估纳入同一次交付。Team 定义谁可以参与，协作定义规定如何工作。项目内可直接启用团队，也可独立发布。Teams 记录协作验收，Pack 对其委托保留最终业务决定。

[七项产品决策](docs/product/blueprint.md#s9)已定稿。Agent 可按授权从创建任务到最终验收全程自主完成。低风险、可核对的简单工作允许自验，复杂、重要或风险不明的任务默认由独立成员复核。业务方指定的真人审批和外部终验仍然有效。

以产品蓝图为交付和验收依据。技术架构稿保留既有工程方案，两套原型是本地模拟。实际接口、执行结果与业务效果需要用真实运行记录验证。

## 文档入口

| 分类 | 文档 |
| --- | --- |
| 产品 | [产品蓝图](docs/product/blueprint.md) · [可视化讲解](docs/product/blueprint-guide.html) |
| 技术架构 | [总体架构设计](docs/architecture/design.md) · [跨语言分层与契约](docs/architecture/backend-implementation.md) · [Java 后端技术架构](docs/architecture/java/backend-java-imple.md) · [Java 应用功能清单](docs/architecture/java/backend-java-features.md) · [Agent 接入：opencode + ACP](docs/architecture/java/agent-access-opencode-acp.md) · [Java 分期排期](docs/architecture/java/java-delivery-plan.md) · [一期表结构](docs/architecture/java/phase1-db-schema.md) · [一期接口](docs/architecture/java/phase1-api.md) · [可视化讲解](docs/architecture/design-guide.html) |
| 跨语言契约 | [契约目录说明](contracts/README.md) · [Worker gRPC Proto](contracts/proto/cimi/teams/worker/v1/worker.proto) · [Mailbox 唤醒事件 Schema](contracts/events/mailbox-ready.schema.json) |
| 调研 | [建设必要性](docs/research/construction-rationale.html) · [核心能力对比](docs/research/capability-comparison.html) |
| 统一交互原型 | [打开 Cimi Teams 离线单文件](prototype/Cimi-Teams.html) · [源码入口](prototype/cimi-chat/index.html) · [体验路线](prototype/cimi-chat/README.md) · [工作台预览](prototype/cimi-chat/shots/desk.png) |
| 旧版工作台对照 | [IM + 编排工作台原型](prototype/teams-im/index.html) · [原型说明](prototype/teams-im/README.md) |

Markdown 可以在 GitHub 上直接阅读。在本机用浏览器打开 `prototype/Cimi-Teams.html`。选「继续验收」回到华东报告 v1，或选「从头体验」从提问开始。左侧「体验指南」列出其他场景。反馈保存在当前浏览器，可在「我的反馈」复制或导出。

## 评审入口

- 从[产品体验](docs/product/blueprint.md#s4)与[业务场景](docs/product/blueprint.md#s6)看用户如何交办、协作、变更、接手与验收。
- 从[需求与验收对照](docs/product/blueprint.md#s7)查阅 18 项能力、42 条需求和 50 个验收用例。[价值度量](docs/product/blueprint.md#pilot-comparison)说明如何对照单 Agent、Matrix 和 Cimi Teams。
- 从[补充成员](docs/product/blueprint.md#c01)、[编排调整](docs/product/blueprint.md#c03)和[验收方式](docs/product/blueprint.md#c09)了解任务如何自主完成。[运行中变更](docs/product/blueprint.md#change-matrix)列明谁能决定、何时生效和已有结果如何处理。[架构验收用例](docs/architecture/design.md#s21)可供技术核对。

## 协作开发

需求和待议问题可记录在 GitHub Issues。代码和文档变更可在独立分支上提交，通过 Pull Request 一起评审。
