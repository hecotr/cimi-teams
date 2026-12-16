package com.cimi.teams.search.api;

import java.time.LocalDateTime;

/**
 * 搜索模块对外门面契约（{@code search.api}，SR-002 ~ SR-004）。
 *
 * <p>严格遵守 Spring Modulith 边界，严禁跨模块直接访问底层表，统一经 {@code ImFacade} 与 {@code TaskFacade} 实现会话消息与团队任务搜索。
 */
public interface SearchFacade {

  /**
   * 会话内消息搜索（按关键词、发送者、时间范围过滤，自动跳过已撤回消息，SR-002 / SR-004）。
   *
   * @param userId 已认证真人用户
   * @param conversationId 会话 ID
   * @param keyword 可选关键词（大小写不敏感子串匹配）
   * @param senderMemberId 可选发送者成员 ID
   * @param fromTime 可选起始时间（含）
   * @param toTime 可选结束时间（含）
   * @param afterSeq 可选起始扫描序号（默认 0）
   * @param limit 可选返回条数上限（默认 20，最大 100）
   * @return 消息搜索结果
   */
  MessageSearchResultDto searchConversationMessages(
      String userId,
      String conversationId,
      String keyword,
      String senderMemberId,
      LocalDateTime fromTime,
      LocalDateTime toTime,
      Long afterSeq,
      Integer limit);

  /**
   * 团队内任务搜索（按标题/描述关键词、状态、优先级、执行者过滤，SR-003）。
   *
   * @param userId 已认证真人用户
   * @param teamId 团队 ID
   * @param keyword 可选关键词（匹配标题或描述）
   * @param status 可选任务状态筛选
   * @param priority 可选优先级筛选
   * @param assigneeMemberId 可选执行者成员 ID 筛选
   * @param limit 可选返回条数上限（默认 20，最大 100）
   * @return 任务搜索结果
   */
  TaskSearchResultDto searchTeamTasks(
      String userId,
      String teamId,
      String keyword,
      String status,
      String priority,
      String assigneeMemberId,
      Integer limit);
}
