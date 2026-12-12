package com.cimi.teams.im.application;

import com.cimi.teams.im.api.ActiveDraftDto;
import com.cimi.teams.im.api.MessageDto;
import com.cimi.teams.im.api.StreamFrameCommand;
import com.cimi.teams.im.api.StreamSnapshotDto;
import com.cimi.teams.im.domain.ActivationTerminalState;
import com.cimi.teams.im.domain.StreamFrameType;
import com.cimi.teams.im.domain.StreamTerminationMapper;
import com.cimi.teams.im.domain.StreamTerminationResult;
import com.cimi.teams.im.infrastructure.StreamDraftStore;
import com.cimi.teams.im.infrastructure.WsSessionPushPort;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

/**
 * Agent 流式输出草稿管理与帧推送服务（IM-043 / R5 / R6）。
 *
 * <p>负责维护 Redis 草稿快照与 {@code act:draft:{draftId}:seq} 递增计数器，并按 R6 终止映射表向 WebSocket 订阅者广播 {@code
 * STREAM_START/DELTA/TOOL/PLAN/END/ABORT}。
 */
@Service
public class ImStreamService {

  private final StreamDraftStore draftStore;
  private final ObjectProvider<WsSessionPushPort> wsPushPortProvider;
  private final WsSessionPushPort directWsPushPort;

  /**
   * Spring 自动装配构造器（延迟解析 {@link WsSessionPushPort} 避免循环依赖）。
   *
   * @param draftStore 流式草稿存储
   * @param wsPushPortProvider 可选 WebSocket 推送端口
   */
  @Autowired
  public ImStreamService(
      StreamDraftStore draftStore, ObjectProvider<WsSessionPushPort> wsPushPortProvider) {
    this.draftStore = Objects.requireNonNull(draftStore, "draftStore must not be null");
    this.wsPushPortProvider = wsPushPortProvider;
    this.directWsPushPort = null;
  }

  /**
   * 单元测试友好构造器。
   *
   * @param draftStore 流式草稿存储
   * @param wsPushPort WebSocket 推送端口（可为 {@code null}）
   */
  public ImStreamService(StreamDraftStore draftStore, WsSessionPushPort wsPushPort) {
    this.draftStore = Objects.requireNonNull(draftStore, "draftStore must not be null");
    this.wsPushPortProvider = null;
    this.directWsPushPort = wsPushPort;
  }

  /**
   * 处理并广播一条流式草稿帧（R5 / R6）。
   *
   * @param command 流式帧命令
   */
  public void publishStreamFrame(StreamFrameCommand command) {
    Objects.requireNonNull(command, "command must not be null");
    StreamFrameType frameType =
        StreamFrameType.valueOf(command.frameType().trim().toUpperCase(Locale.ROOT));
    switch (frameType) {
      case STREAM_START -> {
        draftStore.startDraft(
            command.conversationId(),
            command.draftId(),
            command.activationId(),
            command.senderMemberId(),
            command.replyToMessageId(),
            command.attempt());
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("conversationId", command.conversationId());
        data.put("draftId", command.draftId());
        data.put("activationId", command.activationId());
        data.put("attempt", Math.max(1, command.attempt()));
        data.put("senderMemberId", command.senderMemberId());
        data.put("replyToMessageId", command.replyToMessageId());
        broadcast(command.conversationId(), StreamFrameType.STREAM_START.name(), data);
      }
      case STREAM_DELTA -> {
        long deltaSeq = draftStore.appendDelta(command.draftId(), command.deltaText());
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("draftId", command.draftId());
        data.put("activationId", command.activationId());
        data.put("attempt", Math.max(1, command.attempt()));
        data.put("deltaSeq", deltaSeq);
        data.put("text", command.deltaText() == null ? "" : command.deltaText());
        broadcast(command.conversationId(), StreamFrameType.STREAM_DELTA.name(), data);
      }
      case STREAM_TOOL -> {
        Map<String, Object> toolCall = new LinkedHashMap<>();
        toolCall.put("toolCallId", command.toolCallId());
        toolCall.put("title", command.toolTitle());
        toolCall.put("kind", command.toolKind());
        toolCall.put("status", command.toolStatus());
        draftStore.recordToolProgress(command.draftId(), toolCall);

        Map<String, Object> data = new LinkedHashMap<>();
        data.put("draftId", command.draftId());
        data.put("activationId", command.activationId());
        data.put("attempt", Math.max(1, command.attempt()));
        data.putAll(toolCall);
        broadcast(command.conversationId(), StreamFrameType.STREAM_TOOL.name(), data);
      }
      case STREAM_PLAN -> {
        List<Map<String, Object>> entries =
            command.planEntries() == null ? List.of() : command.planEntries();
        draftStore.updatePlan(command.draftId(), entries);

        Map<String, Object> data = new LinkedHashMap<>();
        data.put("draftId", command.draftId());
        data.put("activationId", command.activationId());
        data.put("attempt", Math.max(1, command.attempt()));
        data.put("entries", entries);
        broadcast(command.conversationId(), StreamFrameType.STREAM_PLAN.name(), data);
      }
      case STREAM_END -> {
        draftStore.finishDraft(command.conversationId(), command.draftId());
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("draftId", command.draftId());
        data.put("activationId", command.activationId());
        data.put("attempt", Math.max(1, command.attempt()));
        data.put("posted", command.posted());
        data.put("message", command.finalMessage());
        broadcast(command.conversationId(), StreamFrameType.STREAM_END.name(), data);
      }
      case STREAM_ABORT -> {
        draftStore.finishDraft(command.conversationId(), command.draftId());
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("draftId", command.draftId());
        data.put("activationId", command.activationId());
        data.put("attempt", Math.max(1, command.attempt()));
        data.put("reason", command.abortReason());
        data.put("message", command.finalMessage());
        broadcast(command.conversationId(), StreamFrameType.STREAM_ABORT.name(), data);
      }
    }
  }

  /**
   * 按 R6 终止映射表收尾一条流式草稿并广播对应的 {@code STREAM_END} 或 {@code STREAM_ABORT} 帧。
   *
   * @param conversationId 会话 ID
   * @param draftId 流式草稿 ID
   * @param activationId Activation ID
   * @param senderMemberId Agent 成员 ID
   * @param attempt 尝试序号
   * @param terminalState Activation 终态或宕机对账场景
   * @param autoPostOutput 是否开启自动发布正式输出
   * @param finalMessage 关联的正式消息（可为 {@code null}）
   * @return 终止映射结果
   */
  public StreamTerminationResult completeActivationStream(
      String conversationId,
      String draftId,
      String activationId,
      String senderMemberId,
      int attempt,
      ActivationTerminalState terminalState,
      boolean autoPostOutput,
      MessageDto finalMessage) {
    Optional<StreamSnapshotDto> snapshot = draftStore.finishDraft(conversationId, draftId);
    boolean hasText =
        snapshot
            .map(s -> s.accumulatedText() != null && !s.accumulatedText().isBlank())
            .orElse(finalMessage != null);

    StreamTerminationResult mapped =
        StreamTerminationMapper.map(terminalState, autoPostOutput, hasText);

    Map<String, Object> data = new LinkedHashMap<>();
    data.put("draftId", draftId);
    data.put("activationId", activationId);
    data.put("attempt", Math.max(1, attempt));
    if (mapped.frameType() == StreamFrameType.STREAM_END) {
      data.put("posted", mapped.posted());
      data.put("message", mapped.posted() ? finalMessage : null);
    } else {
      data.put("reason", mapped.abortReason().name());
      data.put("message", mapped.shouldPersistInterruptedMessage() ? finalMessage : null);
    }
    broadcast(conversationId, mapped.frameType().name(), data);
    return mapped;
  }

  /**
   * 按 Activation ID 获取流式草稿完整快照（R5）。
   *
   * @param activationId Activation ID
   * @return 草稿快照
   */
  public Optional<StreamSnapshotDto> getStreamSnapshot(String activationId) {
    return draftStore.findByActivationId(activationId);
  }

  /**
   * 获取会话当前进行中的流式草稿列表（供 {@code SUB_ACK.activeDrafts} 返回，R5）。
   *
   * @param conversationId 会话 ID
   * @return 活跃草稿列表
   */
  public List<ActiveDraftDto> listActiveDrafts(String conversationId) {
    return draftStore.listActiveDrafts(conversationId);
  }

  private void broadcast(String conversationId, String frameType, Map<String, Object> data) {
    WsSessionPushPort pushPort =
        directWsPushPort != null
            ? directWsPushPort
            : (wsPushPortProvider == null ? null : wsPushPortProvider.getIfAvailable());
    if (pushPort != null) {
      pushPort.broadcastToConversation(conversationId, frameType, data);
    }
  }
}
