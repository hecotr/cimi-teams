# Cimi Teams

Cimi Teams 是面向企业的多人、多 Agent 协作能力。团队成员围绕同一任务分工、沟通、共享上下文与产物，并跟踪进度和验收交付。Cimi Teams 管理团队、任务和协作过程，Cimi Harness 提供 Agent 执行能力。

首期由 Cimi Pack 委托项目内已启用且已授权的团队。Teams 跟踪每版产物和协作验收，Pack 记录最终业务验收。独立发布、分享及 Team as Agent 安排在后续开放阶段。

## 文档入口

| 分类 | 文档 |
| --- | --- |
| 产品 | [产品蓝图及规划](docs/product/blueprint.md) · [可视化讲解](docs/product/blueprint-guide.html) |
| 技术架构 | [总体架构设计](docs/architecture/design.md) · [跨语言分层与契约](docs/architecture/backend-implementation.md) · [Java 后端技术架构](docs/architecture/java/backend-java-imple.md) · [Java 应用功能清单](docs/architecture/java/backend-java-features.md) · [Agent 接入：opencode + ACP](docs/architecture/java/agent-access-opencode-acp.md) · [Java 分期排期](docs/architecture/java/java-delivery-plan.md) · [一期表结构](docs/architecture/java/phase1-db-schema.md) · [一期接口](docs/architecture/java/phase1-api.md) · [可视化讲解](docs/architecture/design-guide.html) |
| 跨语言契约 | [契约目录说明](contracts/README.md) · [Worker gRPC Proto](contracts/proto/cimi/teams/worker/v1/worker.proto) · [Mailbox 唤醒事件 Schema](contracts/events/mailbox-ready.schema.json) |
| 调研 | [建设必要性](docs/research/construction-rationale.html) · [核心能力对比](docs/research/capability-comparison.html) |

Markdown 可以在 GitHub 上直接阅读。HTML 可以下载后用浏览器打开。

首个试点覆盖开发提交、独立测试、需求变更和业务驳回。[产品试点与对照口径](docs/product/blueprint.md#pilot-comparison)列出三条对照路线和四项指标，[架构验收用例](docs/architecture/design.md#s21)列出版本、待办及返工的预期行为。

## 协作开发

需求和待议问题可记录在 GitHub Issues。代码和文档变更可在独立分支上提交，通过 Pull Request 一起评审。
