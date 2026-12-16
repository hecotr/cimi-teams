package com.cimi.teams.router.api;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 消息路由决策结果 DTO，对应 {@code rt_route_decision} 表（AG-001 / OPS-007）。
 *
 * @param id 路由决策主键 ID
 * @param messageId 关联消息 ID
 * @param conversationId 所属 IM 会话 ID
 * @param teamSessionId 所属协作会话 ID
 * @param action 路由动作（{@code NONE} / {@code WAKE_AGENTS}）
 * @param path 执行路径（{@code NONE} / {@code FAST} / {@code SLOW}）
 * @param targetMemberIds 被唤醒的目标 Agent 成员 ID 列表
 * @param ruleCode 命中规则编码
 * @param ruleVersion 规则/协作定义版本标识
 * @param reason 可读决策理由
 * @param blockedByGuard 是否被 Guard 拦截
 * @param createTime 创建时间（北京时间）
 */
public record RouteDecisionDto(
    String id,
    String messageId,
    String conversationId,
    String teamSessionId,
    String action,
    String path,
    List<String> targetMemberIds,
    String ruleCode,
    String ruleVersion,
    String reason,
    boolean blockedByGuard,
    LocalDateTime createTime) {

  /** 紧凑构造器：防御性拷贝目标列表。 */
  public RouteDecisionDto {
    targetMemberIds = targetMemberIds == null ? List.of() : List.copyOf(targetMemberIds);
  }
}
