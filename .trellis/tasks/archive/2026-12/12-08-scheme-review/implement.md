# Implement

按文件分成三组，由三个代理并行修订，组与组之间不共用文件：

1. W1：`phase1-db-schema.md`、`contracts/events/mailbox-ready.schema.json`、`contracts/proto/.../worker.proto`
2. W2：`phase1-api.md`
3. W3：`backend-java-imple.md`、`backend-java-features.md`、`agent-access-opencode-acp.md`、`design.md`、`java-delivery-plan.md`

修订完成后的检查：
- `git diff --stat`
- 用 `git diff` 统计公共字段相关的行，确认没有删除
- proto 编译、JSON Schema 校验、`./mvnw verify`
- 另起一个核验代理，逐条核对 R1–R35 是否都已落地

回滚：`git checkout -- docs contracts`
