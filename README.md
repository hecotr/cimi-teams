# Cimi Teams

## V5.0 本地联调

独立部署请参考[本机生产配置与验收范围](docs/product/Cimi_Teams_V5_生产交付.md)和[运行包操作指南](scripts/production/RUNBOOK.md)。报告中指向 `outputs/` 的文件由本机验收生成，运行包和逐次验收证据单独保存。

在仓库根目录运行 `./scripts/v5/start.sh`，等待“Cimi Teams 已就绪”后打开 [V5 工作台](http://127.0.0.1:5186/)。需 JDK 17、Node.js 22 以上及支持 `!override` 的 Docker Compose。首次启动会安装依赖、构建前端与 Worker，并在独立的本地数据库中执行 Java 迁移。

从右上角「本地联调」切换账号。在两个独立标签中分别以林澈、陆辰打开[研发小队](http://127.0.0.1:5186/#/team/sprint)，可以互发消息、交接附件、提交成果和验收。真实运行记录见[运行与效能](http://127.0.0.1:5186/#/monitor)。

[联调指南、十项业务验收与能力边界](docs/product/Cimi_Teams_V5_联调与验收.md) · [启动脚本](scripts/v5/start.sh) · [Worker 配置](worker/README.md) · [可复跑的业务验收](prototype/cimi-teams-v5/tests/acceptance.mjs)

## V5.0 离线原型评审

**[打开 Cimi Teams V5.0](prototype/cimi-teams-v5/dist/index.html)** · [产品设计与完整蓝图](docs/product/Cimi_Teams_V5.0_产品设计与完整蓝图.md) · [体验指南与源码](prototype/cimi-teams-v5/README.md) · [逐模块评审对照](prototype/cimi-teams-v5/docs/评审对照.md) · [回归记录](prototype/cimi-teams-v5/docs/测试结果.md)

下载或检出后，用浏览器打开单文件 `prototype/cimi-teams-v5/dist/index.html`。在工作台选择「经营分析团队」，问「上周华东退货率是多少？」。在同一个群里继续说「按品类找原因，明早给我一页报告」，确认后进入独立任务会话。

也可以点击「研发小队 → Bot 收藏功能」，一边聊天，一边在右侧查看任务图、邀请专家或委托其他团队。每个 Team 有一个固定公共讨论，每个任务有一个独立会话。工作台右侧保留待办和最近参与的工作。

[工作台](prototype/cimi-teams-v5/docs/screens/home.png) · [公共讨论](prototype/cimi-teams-v5/docs/screens/public.png) · [任务图](prototype/cimi-teams-v5/docs/screens/task.png) · [成果验收](prototype/cimi-teams-v5/docs/screens/accept.png) · [手机布局](prototype/cimi-teams-v5/docs/screens/phone.png)

V5 离线版使用隔离的浏览器本地数据。模型、设备、审批、费用和外部调用均为模拟。下方保留 V4 与早期设计资料，当前产品规则以 V5 蓝图为准。

## V4.0 历史交互原型

[打开 Cimi Teams](prototype/cimi-teams-web/dist/index.html) · [源码和体验指南](prototype/cimi-teams-web/README.md) · [V4 产品蓝图](docs/product/Cimi_Teams_V4.0_产品设计与完整蓝图.md) · [回归记录](prototype/cimi-teams-web/docs/测试结果.md)

用浏览器直接打开单文件。选择「Teams → 研发小队」进入[公共讨论](prototype/cimi-teams-web/docs/screens/team-public.png)，点击「消息中心接口重构」进入[独立任务会话](prototype/cimi-teams-web/docs/screens/team-task.png)。中间聊天，右侧查看任务图。数据和执行均为本地模拟。

## V4.0 早期评审版

[打开上一版离线原型](prototype/Cimi-Teams-V4.html) · [V4.0 产品设计与完整蓝图](docs/product/Cimi_Teams_V4.0_产品设计与完整蓝图.md) · [八条体验路线](prototype/cimi-v4/README.md) · [页面与需求对照](prototype/cimi-v4/COVERAGE.md) · [测试记录](prototype/cimi-v4/TESTS.md)

下载或检出后，直接用浏览器打开 HTML。点击「软件开发小队」进入[公共讨论](prototype/cimi-v4/shots/public.png)，点击任务卡进入[独立任务会话](prototype/cimi-v4/shots/task.png)。中间聊天，右侧查看任务图和交付成果。数据与外部执行均为本地模拟。左下角可以打开体验指南和记录反馈。

## 既有产品与架构资料

Cimi Teams 是面向企业的多人、多 Agent 协作能力。团队成员围绕同一任务分工、沟通、共享上下文与产物，并跟踪进度和验收交付。Cimi Teams 管理团队、任务和协作过程，Cimi Harness 提供 Agent 执行能力。

[产品蓝图](docs/product/blueprint.md)把团队协作、业务委托、对外服务、异构执行和团队评估纳入同一次交付。Team 定义谁可以参与，协作定义规定如何工作。项目内可直接启用团队，也可独立发布。Teams 记录协作验收，Pack 对其委托保留最终业务决定。

[七项产品决策](docs/product/blueprint.md#s9)已定稿。Agent 可按授权从创建任务到最终验收全程自主完成。低风险、可核对的简单工作允许自验，复杂、重要或风险不明的任务默认由独立成员复核。业务方指定的真人审批和外部终验仍然有效。

以对应版本的产品蓝图为交付和验收依据。技术架构稿保留既有工程方案，各版原型均为本地模拟。实际接口、执行结果与业务效果需要用真实运行记录验证。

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
