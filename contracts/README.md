# Cimi Teams 跨语言契约（Single Source of Truth）

本目录是 Cimi Teams 后端 **Java 模块化单体（IM + 确定性协作事实层）** 与 **Dispatch Worker / Agent Runtime（推荐 TypeScript）** 之间的唯一权威契约来源，对应 [跨语言分层与契约](../docs/architecture/backend-implementation.md) 与 [一期对外接口](../docs/architecture/java/phase1-api.md)。

## 目录结构

```text
contracts/
├── proto/
│   └── cimi/teams/worker/v1/
│       └── worker.proto          # Worker ↔ Java gRPC 契约（Mailbox / Context / ExecutionContext / Activation / Permission / Control / Reconcile）
├── events/
│   └── mailbox-ready.schema.json # Kafka teams.mailbox 唤醒事件 JSON Schema
└── openapi/                      # 待一期 M1.1 补齐 REST OpenAPI 3.1（对应 phase1-api.md）
```

## 变更流程

1. **先改契约，再改代码**：任何跨语言字段、枚举或错误码调整必须先提交本目录变更。
2. **向后兼容检查**：Protobuf 字段编号不可复用，CI 接入 `buf lint` 与 `buf breaking` 检查兼容性。
3. **双端代码生成**：Java（`grpc-java`）与 Worker（TS/Go）均从本目录生成强类型桩代码，禁止口头约定字段。
