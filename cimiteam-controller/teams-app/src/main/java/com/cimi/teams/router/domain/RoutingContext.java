package com.cimi.teams.router.domain;

import java.util.List;
import java.util.Set;

/**
 * 确定性路由引擎输入上下文值对象（纯 Java 领域模型）。
 *
 * @param senderType 发送者类型（{@code HUMAN} / {@code AGENT} / {@code SYSTEM} / {@code ASSISTANT}）
 * @param senderMemberId 发送者团队成员 ID（系统消息可为空）
 * @param interactionMode 交互意图（{@code NORMAL} / {@code ASIDE} / {@code FAST_ASK}）
 * @param causationType 触发来源类型（可为空，含 {@code FAST_PATH}）
 * @param agentReadable 写入时捕获的会话 {@code agents_can_read} 快照（R10）
 * @param mentions 结构化 @ 提及列表
 * @param activeAgentMemberIds 当前团队活跃（{@code ACTIVE}）的 Agent 成员 ID 集合
 * @param activeAgentLeaderMemberId 当前团队活跃的 Agent Leader 成员 ID（无或为真人时为 {@code null}）
 * @param explicitMentionEnabled 是否开启显式 @ 唤醒
 * @param leaderDefaultForHumanEnabled 是否在无显式 @ 时对真人消息启用 Leader 默认响应（R26）
 * @param fastAskDegradedToNormal 一期是否将 {@code FAST_ASK} 降级按 {@code NORMAL} 处理（R28）
 */
public record RoutingContext(
    String senderType,
    String senderMemberId,
    String interactionMode,
    String causationType,
    boolean agentReadable,
    List<RoutingMention> mentions,
    Set<String> activeAgentMemberIds,
    String activeAgentLeaderMemberId,
    boolean explicitMentionEnabled,
    boolean leaderDefaultForHumanEnabled,
    boolean fastAskDegradedToNormal) {

  /** 紧凑构造器：防御性拷贝集合字段。 */
  public RoutingContext {
    mentions = mentions == null ? List.of() : List.copyOf(mentions);
    activeAgentMemberIds =
        activeAgentMemberIds == null ? Set.of() : Set.copyOf(activeAgentMemberIds);
  }
}
