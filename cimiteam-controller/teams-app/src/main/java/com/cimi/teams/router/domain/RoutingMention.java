package com.cimi.teams.router.domain;

/**
 * 纯领域结构化提及值对象（与 {@code im.api} 解耦）。
 *
 * @param targetType 提及目标类型（{@code MEMBER} / {@code LEADER} / {@code ALL_HUMANS}）
 * @param targetMemberId 目标成员 ID（{@code MEMBER} 时非空，{@code LEADER} 时可选）
 */
public record RoutingMention(String targetType, String targetMemberId) {}
