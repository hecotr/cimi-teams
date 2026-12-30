package com.cimi.teams.approval.api;

/**
 * 处理真人待办唯一决定命令（TD-003 / TD-021 / TD-033 / AG-065）。
 *
 * @param todoId 待办 ID（必填）
 * @param decidedBy 决策人用户 ID（必填）
 * @param decision 决定取值（如 {@code APPROVE}/{@code REJECT}/{@code ALLOW_ONCE}/{@code
 *     ALLOW_ALWAYS}/{@code REJECT_ONCE}/{@code REJECT_ALWAYS}/{@code ANSWERED}/{@code
 *     CONTINUE}/{@code STOP}）
 * @param comment 意见、驳回原因或答复内容（{@code REJECT}/{@code ANSWERED} 时必填）
 * @param reworkTarget 可选返工目标说明（验收驳回时使用）
 * @param via 处理入口（{@code WORKBENCH}/{@code IM_CARD}/{@code PACK}/{@code SYSTEM}，默认 {@code
 *     WORKBENCH}）
 * @param expectedVersion 可选乐观锁预期版本号（传入时在 CAS SQL 中联合校验）
 * @param rememberInSession 可选是否在成员会话内记住工具权限规则（仅 {@code PERMISSION_APPROVAL} 生效）
 * @param patternHint 可选会话规则匹配模式提示（仅 {@code PERMISSION_APPROVAL} 生效）
 */
public record DecideTodoCommand(
    String todoId,
    String decidedBy,
    String decision,
    String comment,
    String reworkTarget,
    String via,
    Integer expectedVersion,
    boolean rememberInSession,
    String patternHint) {}
