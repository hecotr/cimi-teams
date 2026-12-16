# 整体方案二次评审与兼容性重设计

## Goal

对 `docs/architecture` 下的整套设计、`contracts/` 和 `cimiteam-controller` 骨架做对抗式评审，找出互相矛盾的地方和缺口，再按兼容的方式修订文档和契约。IM 部分以 `feat/im-agent-contract` 分支的提交 bbdc9b0 为基线。

## Constraints

- 公共字段不能删减。新增的表要带全部公共字段，已有的表只允许新增列。
- bbdc9b0 契约只增不改。proto 用新的字段号，JSON 和 WS 只新增可选字段或枚举值。
- 已确认的决策不推翻。需要例外时，写明适用范围和退出条件。

## Acceptance Criteria

- [x] design.md 中 R1–R35 的每一条，在对应文档里都有落点：要么已修订，要么写明延期到哪一期。
- [x] worker.proto 编译通过（`./mvnw -pl teams-contracts package`），并且没有删除或重新编号任何字段。
- [x] mailbox-ready.schema.json 是合法的 JSON Schema。
- [x] 抽查任意一张表，公共字段都完整，没有被删除或改动。
- [x] `./mvnw verify` 仍然通过。
