package com.cimi.teams.im.api;

/**
 * 发送消息时携带的结构化 @ 提及输入。
 *
 * @param targetType 提及目标类型（{@code MEMBER} / {@code LEADER} / {@code ALL_HUMANS}）
 * @param memberId 目标团队成员 ID（{@code MEMBER} 时必填）
 */
public record MentionInput(String targetType, String memberId) {}
