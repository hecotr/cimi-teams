package com.cimi.teams.router.api;

import com.cimi.teams.im.api.MessageMentionDto;
import java.util.List;
import java.util.Objects;

/**
 * 消息路由决策命令（AG-001）。
 *
 * @param conversationId 所属 IM 会话 ID（必填）
 * @param teamId 所属团队 ID（必填）
 * @param teamSessionId 所属协作会话 ID（可选，为空时回退至 {@code conversationId}）
 * @param taskId 关联任务 ID（可选，存在时透传给 Guard 执行 R27 围栏校验）
 * @param messageId 消息 ID（必填，幂等键）
 * @param senderMemberId 发送者团队成员 ID
 * @param senderType 发送者类型（{@code HUMAN}/{@code AGENT}/{@code SYSTEM}/{@code ASSISTANT}）
 * @param interactionMode 交互意图（{@code NORMAL}/{@code ASIDE}/{@code FAST_ASK}）
 * @param causationType 触发来源类型（可为空，含 {@code FAST_PATH}）
 * @param agentReadable 写入时捕获的会话 {@code agents_can_read} 快照（R10）
 * @param mentions 结构化 @ 提及列表
 * @param chainDepth 链式唤醒深度（R25）
 * @param activeConcurrentTurns 当前团队活跃并发 Turn 数（可选，默认 0）
 */
public record RouteMessageCommand(
    String conversationId,
    String teamId,
    String teamSessionId,
    String taskId,
    String messageId,
    String senderMemberId,
    String senderType,
    String interactionMode,
    String causationType,
    boolean agentReadable,
    List<MessageMentionDto> mentions,
    int chainDepth,
    int activeConcurrentTurns) {

  /** 紧凑构造器：校验必填字段并防御性拷贝提及列表。 */
  public RouteMessageCommand {
    Objects.requireNonNull(conversationId, "conversationId must not be null");
    Objects.requireNonNull(teamId, "teamId must not be null");
    Objects.requireNonNull(messageId, "messageId must not be null");
    Objects.requireNonNull(senderType, "senderType must not be null");
    Objects.requireNonNull(interactionMode, "interactionMode must not be null");
    mentions = mentions == null ? List.of() : List.copyOf(mentions);
  }
}
