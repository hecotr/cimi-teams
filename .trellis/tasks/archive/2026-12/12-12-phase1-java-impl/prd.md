# 第一期 Java 侧全模块实现（cimiteam-controller）

## Goal

按 `docs/architecture/java/java-delivery-plan.md`、`phase1-db-schema.md`、`phase1-api.md`、`backend-java-imple.md`、`agent-access-opencode-acp.md` 与 `contracts/` 契约，按里程碑顺序实现 Cimi Teams Java 侧第一期全部功能模块，严格遵守 TDD 与阿里巴巴 Java 开发规范，每个独立模块产出一份对接与接口文档，最终完成端到端冒烟测试与全量验收。

## Milestones

- [x] **M1.1 地基**：9 个 `teams-platform` 模块 + `iam` + `project`
- [x] **M1.2 IM 与团队管理**：`org` + `definition` + `agent` + `im`（REST + WebSocket 网关 `/ws`）
- [x] **M1.3 任务与待办产物**：`task` + `workspace` + `approval` + `notification`
- [x] **M1.4 Agent 协作链路与支撑模块**：`session` + `router` + `guard` + `mailbox`（gRPC Worker 契约 + MCP Server Tools + 对账/唤醒）+ `context`/`event`/`budget`/`audit`/`admin`/`search`/`query`/`ops`
- [x] **M1.5 端到端冒烟测试**：`teams-it` 全链路冒烟测试与 `./mvnw verify` 全绿

## Acceptance Criteria

- [x] 所有子任务严格遵守 TDD（先写测试后写实现）与阿里巴巴 Java 开发规范，并通过主代理验收。
- [x] 每个独立功能模块均在 `docs/modules/<module>.md` 输出完整的整体功能对接文档与接口文档。
- [x] 严格遵守 Spring Modulith 模块边界与 ArchUnit 架构规则，公共字段完整无删减，契约 100% 兼容。
- [x] `./mvnw verify`（Spotless + 单测 + 架构测试 + Testcontainers 集成与冒烟测试）全绿。
