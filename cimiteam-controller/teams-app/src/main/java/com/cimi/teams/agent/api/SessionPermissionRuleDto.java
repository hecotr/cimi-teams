package com.cimi.teams.agent.api;

import java.time.LocalDateTime;

/**
 * 会话级权限规则 DTO（映射 {@code agt_session_permission_rule}，AG-066）。
 *
 * @param id 规则记录 ID
 * @param memberSessionId 所属成员会话 ID
 * @param toolKind 工具类型
 * @param pattern 匹配模式（命令前缀、路径前缀或通配符；为空表示该工具全部）
 * @param decision 记住的决策（{@code ALLOW_ALWAYS} / {@code REJECT_ALWAYS}）
 * @param sourceTodoId 来源人工待办 ID
 * @param revokedAt 撤销时间（未撤销时为 {@code null}）
 * @param revokedBy 撤销操作人 ID
 * @param createTime 创建时间（北京时间）
 */
public record SessionPermissionRuleDto(
    String id,
    String memberSessionId,
    String toolKind,
    String pattern,
    String decision,
    String sourceTodoId,
    LocalDateTime revokedAt,
    String revokedBy,
    LocalDateTime createTime) {}
