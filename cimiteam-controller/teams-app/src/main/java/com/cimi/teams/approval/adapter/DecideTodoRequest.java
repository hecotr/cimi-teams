package com.cimi.teams.approval.adapter;

/**
 * 处理真人待办请求体（{@code POST /api/v1/todos/{id}:decide}，{@code phase1-api.md §9}）。
 *
 * @param decision 决定取值（按待办类型校验）
 * @param comment 意见或驳回原因（{@code REJECT} 时必填）
 * @param reworkTarget 可选返工目标说明（验收驳回时使用）
 * @param via 处理入口（{@code WORKBENCH}/{@code IM_CARD}/{@code PACK}，默认 {@code WORKBENCH}）
 * @param expectedVersion 可选乐观锁预期版本号
 * @param rememberInSession 是否在当前成员会话内记住规则（仅权限审批生效）
 * @param patternHint 可选会话级规则匹配模式提示
 */
public record DecideTodoRequest(
    String decision,
    String comment,
    String reworkTarget,
    String via,
    Integer expectedVersion,
    Boolean rememberInSession,
    String patternHint) {}
