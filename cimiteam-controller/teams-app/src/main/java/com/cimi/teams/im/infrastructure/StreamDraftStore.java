package com.cimi.teams.im.infrastructure;

import com.cimi.teams.im.api.ActiveDraftDto;
import com.cimi.teams.im.api.StreamSnapshotDto;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * 流式草稿状态存储抽象（R5 / R6）。
 *
 * <p>默认由 {@link RedisStreamDraftStore} 基于 Redis 实现，并维护 {@code act:draft:{draftId}:seq}
 * 原子计数器；测试环境可直接 Mock。
 */
public interface StreamDraftStore {

  /**
   * 初始化一条流式草稿快照并登记到会话活跃草稿集合。
   *
   * @param conversationId 会话 ID
   * @param draftId 流式草稿 ID
   * @param activationId Activation ID
   * @param senderMemberId Agent 成员 ID
   * @param replyToMessageId 回复引用的消息 ID
   * @param attempt 尝试序号
   * @return 初始化后的快照
   */
  StreamSnapshotDto startDraft(
      String conversationId,
      String draftId,
      String activationId,
      String senderMemberId,
      String replyToMessageId,
      int attempt);

  /**
   * 原子递增 {@code act:draft:{draftId}:seq} 并追加增量文本到草稿快照（R5）。
   *
   * @param draftId 流式草稿 ID
   * @param deltaText 增量文本
   * @return 递增后的 {@code deltaSeq}
   */
  long appendDelta(String draftId, String deltaText);

  /**
   * 更新草稿快照中的工具调用进度。
   *
   * @param draftId 流式草稿 ID
   * @param toolCall 工具进度条目
   */
  void recordToolProgress(String draftId, Map<String, Object> toolCall);

  /**
   * 更新草稿快照中的 Agent 执行计划。
   *
   * @param draftId 流式草稿 ID
   * @param planEntries 执行计划条目列表
   */
  void updatePlan(String draftId, List<Map<String, Object>> planEntries);

  /**
   * 标记草稿为终态并从会话活跃草稿集合移除（保留快照 TTL 供短时回查）。
   *
   * @param conversationId 会话 ID
   * @param draftId 流式草稿 ID
   * @return 终态前最新快照
   */
  Optional<StreamSnapshotDto> finishDraft(String conversationId, String draftId);

  /**
   * 按草稿 ID 查询快照。
   *
   * @param draftId 流式草稿 ID
   * @return 草稿快照
   */
  Optional<StreamSnapshotDto> findByDraftId(String draftId);

  /**
   * 按 Activation ID 查询对应最新草稿快照（供 {@code GET /activations/{id}/stream-snapshot} 使用，R5）。
   *
   * @param activationId Activation ID
   * @return 草稿快照
   */
  Optional<StreamSnapshotDto> findByActivationId(String activationId);

  /**
   * 列出指定会话当前进行中的流式草稿（供 {@code SUB_ACK.activeDrafts} 返回，R5）。
   *
   * @param conversationId 会话 ID
   * @return 活跃草稿摘要列表
   */
  List<ActiveDraftDto> listActiveDrafts(String conversationId);
}
