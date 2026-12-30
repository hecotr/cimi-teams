package com.cimi.teams.im.api;

import java.util.Optional;

/**
 * IM 模块对外门面接口（{@code im.api}）。
 *
 * <p>供 {@code org}、{@code task}、{@code mailbox}、{@code router}、{@code context}、{@code execution}
 * 等其他业务模块在不越过 Spring Modulith 边界的前提下操作会话、消息、流式草稿与连接踢出。
 */
public interface ImFacade {

  /**
   * 创建团队群组（默认群组或主题群组，IM-001）。
   *
   * @param command 创建团队群组命令
   * @return 创建后的会话 DTO
   */
  ConversationDto createTeamChannel(CreateTeamChannelCommand command);

  /**
   * 创建任务会话（{@code TASK_THREAD}，IM-002）。
   *
   * @param command 创建任务会话命令
   * @return 创建后的会话 DTO
   */
  ConversationDto createTaskThread(CreateTaskThreadCommand command);

  /** 仅为当前任务的 Agent 执行者补齐任务会话成员，保留原有成员的可见边界。 */
  void ensureTaskAgent(String teamId, String conversationId, String memberId);

  /** 检查当前 Agent 会话成员资格，返回不可读历史的最后一个消息序号。 */
  long agentHistoryAfter(String conversationId, String memberId);

  /**
   * 发送消息（支持幂等去重、{@code agent_readable} 快照、结构化 @ 与发送者游标推进）。
   *
   * @param command 发送消息命令
   * @return 消息 DTO
   */
  MessageDto sendMessage(SendMessageCommand command);

  /** 仅供 Router 写入当前会话的只读助手答复。 */
  void replyFast(String conversationId, String questionId, String text);

  /** 仅供调度时读取触发消息的参与上限。 */
  ParticipationMode participationMode(String messageId);

  Optional<String> verificationReference(String conversationId, String messageId);

  /**
   * 发送系统消息或结构化业务卡片消息（支持同事务写入 {@code CARD} 任务关联，R12）。
   *
   * @param command 系统/卡片消息命令
   * @return 消息 DTO
   */
  MessageDto sendSystemOrCardMessage(SendSystemOrCardCommand command);

  /**
   * 撤回指定消息并在同事务追加占新 {@code seq} 的 {@code MESSAGE_RECALLED} 墓碑消息（R4）。
   *
   * @param messageId 被撤回消息 ID
   * @param operatorUserId 操作人用户 ID
   * @param adminBypass 是否为团队管理员绕过撤回时间窗口
   * @return 撤回后的原消息 DTO
   */
  MessageDto recallMessage(String messageId, String operatorUserId, boolean adminBypass);

  /**
   * 按 {@code afterSeq} 增量拉取消息（遵循 R2 {@code nextSeq} 规则，Agent 视角自动过滤 {@code
   * agent_readable=false}，R10）。
   *
   * @param conversationId 会话 ID
   * @param afterSeq 起始序号（不含）
   * @param limit 单页上限（默认 50，最大 200）
   * @param agentView 是否以 Agent 上下文拼装视角过滤不可读消息（R10）
   * @return 消息分页结果
   */
  MessagePageDto readMessagesAfterSeq(
      String conversationId, long afterSeq, int limit, boolean agentView);

  /**
   * 建立消息与任务的关联记录（支持 {@code SOURCE} / {@code RELATED} / {@code CARD}，R12）。
   *
   * @param command 关联命令
   * @return 关联记录 DTO
   */
  MessageTaskLinkDto linkMessageToTask(LinkMessageToTaskCommand command);

  /**
   * 发布一条 Agent 流式草稿帧并同步更新 Redis 草稿快照与增量序号（R5 / R6）。
   *
   * @param command 流式帧命令
   */
  void publishStreamFrame(StreamFrameCommand command);

  /**
   * 按 Activation ID 查询流式草稿完整快照（用于断线重连与 {@code deltaSeq} 跳号补齐，R5 / R6）。
   *
   * @param activationId Activation ID
   * @return 草稿快照，不存在时返回 {@link Optional#empty()}
   */
  Optional<StreamSnapshotDto> getStreamSnapshot(String activationId);

  /**
   * 强制断开指定用户的全部在线 WebSocket 连接并发送 {@code KICK(scope=CONNECTION)}（IM-044）。
   *
   * @param userId 用户 ID
   * @param reason 踢出原因（如 {@code REVOKED} / {@code LOGOUT} / {@code TOKEN_EXPIRED}）
   */
  void kickUserConnections(String userId, String reason);

  record ConversationRef(String teamId, String name) {}

  Optional<ConversationRef> visibleConversation(String id, String user);
}
