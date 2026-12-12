package com.cimi.teams.guard.api;

import java.util.List;
import java.util.Objects;

/**
 * 防护准入校验命令（R25 / R27 / AG-044 / BG-007）。
 *
 * @param teamId 所属团队 ID（必填）
 * @param teamSessionId 所属协作会话 ID（必填）
 * @param conversationId 关联 IM 会话 ID（可选）
 * @param taskId 关联任务 ID（可选，存在时执行 R27 暂停/取消围栏检查）
 * @param messageId 触发消息 ID（可选）
 * @param senderMemberId 触发发送者成员 ID（可选）
 * @param targetMemberIds 待唤醒的目标 Agent 成员 ID 列表
 * @param chainDepth 链路唤醒深度（真人触发为 0，Agent 链式触发逐级 +1，R25）
 * @param activeConcurrentTurns 当前团队活跃并发 Turn 数（用于并发准入校验）
 */
public record GuardCheckCommand(
    String teamId,
    String teamSessionId,
    String conversationId,
    String taskId,
    String messageId,
    String senderMemberId,
    List<String> targetMemberIds,
    int chainDepth,
    int activeConcurrentTurns) {

  /** 紧凑构造器：校验核心字段非空并防御性拷贝目标列表。 */
  public GuardCheckCommand {
    Objects.requireNonNull(teamId, "teamId must not be null");
    Objects.requireNonNull(teamSessionId, "teamSessionId must not be null");
    targetMemberIds = targetMemberIds == null ? List.of() : List.copyOf(targetMemberIds);
  }
}
