# Java 二期
范围按 docs/architecture/java/java-delivery-plan.md §3，沿用一期模块边界、公共字段和接口文档。
- [ ] M2.1 发布协作版本，在途任务固定版本，门禁、订阅和 Hook
- [ ] M2.2 授权、预算、接管、记忆与工作台治理
- [ ] M2.3 Pack 幂等委托、状态回推和驳回返工
- [ ] M2.4 全量验证、试点业务验收

## 2026-12-12 开发检查点

JDK 17 全量 ./mvnw verify 通过。Phase1EndToEndSmokeIT 15 个场景、ApplicationStartupIT 3 个场景、ArchitectureTest 与 ModularityTest 均通过。原一期场景和二期新增场景共用一套 Testcontainers 环境。可复现步骤与回归记录在 implement.md。

| 范围 | 本地已有验证 | 仍需实现或对接 |
|---|---|---|
| M2.1 | 阶段发布、任务版本固定、推进回退、退出 CEL、验收订阅 | 通用定义编辑和自治策略、静态订阅及生命周期、Hook 超时与授权跳过、人工 @ 与订阅统一执行去重 |
| M2.2 | 预算停调与追加、记忆、个人委托撤销隔离、交接、版本化验证 | 完整资源权限、外部连接器校验、撤权通知、工作台、IM、Agent 调度和运维增强 |
| M2.3 | 项目 externalRef 校验、重复委托、控制、事件补查、业务驳回返工 | Pack 正式身份与字段、成员同步、签名回推及重试、影响项证据复用 |
| M2.4 | Java 侧集成冒烟 | design.md §21.1 全部用例、真实 Worker 与 Pack 联调、业务试点和上线批准 |
