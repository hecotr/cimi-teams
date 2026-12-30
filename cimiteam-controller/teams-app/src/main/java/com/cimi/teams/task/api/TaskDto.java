package com.cimi.teams.task.api;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 任务详情与摘要 DTO（对外公开契约）。
 *
 * @param id 任务 ID
 * @param teamId 所属团队 ID
 * @param teamSessionId 所属协作会话 ID
 * @param rootId 根任务 ID（根任务为自身 ID）
 * @param parentId 父任务 ID（根任务为 {@code null}）
 * @param depth 层级深度（根任务为 0）
 * @param title 任务标题
 * @param description 任务描述
 * @param completionCriteria 完成条件
 * @param status 任务状态
 * @param paused 是否暂停
 * @param pausedAt 暂停时间
 * @param pausedReason 暂停原因
 * @param blockedReason 阻塞原因
 * @param cancelReason 取消/失败原因
 * @param priority 优先级
 * @param creatorMemberId 创建者成员 ID
 * @param businessOwnerMemberId 业务负责人成员 ID
 * @param assigneeMemberId 当前执行者成员 ID
 * @param acceptorMemberId 验收人成员 ID
 * @param acceptanceMode 验收方式（{@code SELF} / {@code MANUAL}）
 * @param dueAt 截止时间
 * @param startedAt 开始时间
 * @param completedAt 进入终态时间
 * @param currentRound 当前返工轮次
 * @param conversationId 任务会话 ID（{@code TASK_THREAD}）
 * @param workspaceId 任务工作空间 ID（{@code Task Workspace}）
 * @param sourceConversationId 消息转任务时的源会话 ID
 * @param sourceMessageIds 消息转任务时的源消息 ID 列表
 * @param archived 是否已归档
 * @param archivedAt 归档时间
 * @param version 乐观锁版本号
 * @param createTime 创建时间
 * @param updateTime 更新时间
 */
public record TaskDto(
    String id,
    String teamId,
    String teamSessionId,
    String rootId,
    String parentId,
    int depth,
    String title,
    String description,
    String completionCriteria,
    String status,
    boolean paused,
    LocalDateTime pausedAt,
    String pausedReason,
    String blockedReason,
    String cancelReason,
    String priority,
    String creatorMemberId,
    String businessOwnerMemberId,
    String assigneeMemberId,
    String acceptorMemberId,
    String acceptanceMode,
    LocalDateTime dueAt,
    LocalDateTime startedAt,
    LocalDateTime completedAt,
    int currentRound,
    String conversationId,
    String workspaceId,
    String sourceConversationId,
    List<String> sourceMessageIds,
    boolean archived,
    LocalDateTime archivedAt,
    Integer version,
    LocalDateTime createTime,
    LocalDateTime updateTime,
    String participationMode,
    String coordination) {
  public TaskDto(
      String id,
      String teamId,
      String teamSessionId,
      String rootId,
      String parentId,
      int depth,
      String title,
      String description,
      String completionCriteria,
      String status,
      boolean paused,
      LocalDateTime pausedAt,
      String pausedReason,
      String blockedReason,
      String cancelReason,
      String priority,
      String creatorMemberId,
      String businessOwnerMemberId,
      String assigneeMemberId,
      String acceptorMemberId,
      String acceptanceMode,
      LocalDateTime dueAt,
      LocalDateTime startedAt,
      LocalDateTime completedAt,
      int currentRound,
      String conversationId,
      String workspaceId,
      String sourceConversationId,
      List<String> sourceMessageIds,
      boolean archived,
      LocalDateTime archivedAt,
      Integer version,
      LocalDateTime createTime,
      LocalDateTime updateTime) {
    this(
        id,
        teamId,
        teamSessionId,
        rootId,
        parentId,
        depth,
        title,
        description,
        completionCriteria,
        status,
        paused,
        pausedAt,
        pausedReason,
        blockedReason,
        cancelReason,
        priority,
        creatorMemberId,
        businessOwnerMemberId,
        assigneeMemberId,
        acceptorMemberId,
        acceptanceMode,
        dueAt,
        startedAt,
        completedAt,
        currentRound,
        conversationId,
        workspaceId,
        sourceConversationId,
        sourceMessageIds,
        archived,
        archivedAt,
        version,
        createTime,
        updateTime,
        "COLLABORATE",
        "INHERIT");
  }
}
