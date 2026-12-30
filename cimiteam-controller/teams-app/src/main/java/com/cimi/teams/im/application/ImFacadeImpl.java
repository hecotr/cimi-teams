package com.cimi.teams.im.application;

import com.cimi.teams.im.api.ConversationDto;
import com.cimi.teams.im.api.CreateTaskThreadCommand;
import com.cimi.teams.im.api.CreateTeamChannelCommand;
import com.cimi.teams.im.api.ImFacade;
import com.cimi.teams.im.api.LinkMessageToTaskCommand;
import com.cimi.teams.im.api.MessageDto;
import com.cimi.teams.im.api.MessagePageDto;
import com.cimi.teams.im.api.MessageTaskLinkDto;
import com.cimi.teams.im.api.ParticipationMode;
import com.cimi.teams.im.api.SendMessageCommand;
import com.cimi.teams.im.api.SendSystemOrCardCommand;
import com.cimi.teams.im.api.StreamFrameCommand;
import com.cimi.teams.im.api.StreamSnapshotDto;
import java.util.Objects;
import java.util.Optional;
import org.springframework.stereotype.Service;

/** {@link ImFacade} 默认实现，将外部模块的门面调用委派给 IM 应用服务。 */
@Service
public class ImFacadeImpl implements ImFacade {

  private final ImConversationService conversationService;
  private final ImMessageService messageService;
  private final ImStreamService streamService;

  /**
   * 构造 IM 对外门面实现。
   *
   * @param conversationService 会话应用服务
   * @param messageService 消息应用服务
   * @param streamService 流式草稿服务
   */
  public ImFacadeImpl(
      ImConversationService conversationService,
      ImMessageService messageService,
      ImStreamService streamService) {
    this.conversationService =
        Objects.requireNonNull(conversationService, "conversationService must not be null");
    this.messageService = Objects.requireNonNull(messageService, "messageService must not be null");
    this.streamService = Objects.requireNonNull(streamService, "streamService must not be null");
  }

  @Override
  public ConversationDto createTeamChannel(CreateTeamChannelCommand command) {
    return conversationService.createTeamChannel(command);
  }

  @Override
  public ConversationDto createTaskThread(CreateTaskThreadCommand command) {
    return conversationService.createTaskThread(command);
  }

  @Override
  public void ensureTaskAgent(String teamId, String conversationId, String memberId) {
    conversationService.ensureTaskAgent(teamId, conversationId, memberId);
  }

  @Override
  public long agentHistoryAfter(String conversationId, String memberId) {
    return conversationService.agentHistoryAfter(conversationId, memberId);
  }

  @Override
  public ParticipationMode participationMode(String messageId) {
    return messageService.participationMode(messageId);
  }

  @Override
  public Optional<String> verificationReference(String conversationId, String messageId) {
    return messageService.verificationReference(conversationId, messageId);
  }

  @Override
  public MessageDto sendMessage(SendMessageCommand command) {
    return messageService.sendMessage(command);
  }

  @Override
  public void replyFast(String conversationId, String questionId, String text) {
    messageService.replyFast(conversationId, questionId, text);
  }

  @Override
  public MessageDto sendSystemOrCardMessage(SendSystemOrCardCommand command) {
    return messageService.sendSystemOrCardMessage(command);
  }

  @Override
  public MessageDto recallMessage(String messageId, String operatorUserId, boolean adminBypass) {
    return messageService.recallMessage(messageId, operatorUserId, adminBypass);
  }

  @Override
  public MessagePageDto readMessagesAfterSeq(
      String conversationId, long afterSeq, int limit, boolean agentView) {
    return messageService.readMessagesAfterSeq(conversationId, afterSeq, limit, agentView);
  }

  @Override
  public MessageTaskLinkDto linkMessageToTask(LinkMessageToTaskCommand command) {
    return messageService.linkMessageToTask(command);
  }

  @Override
  public void publishStreamFrame(StreamFrameCommand command) {
    streamService.publishStreamFrame(command);
  }

  @Override
  public Optional<StreamSnapshotDto> getStreamSnapshot(String activationId) {
    return streamService.getStreamSnapshot(activationId);
  }

  @Override
  public void kickUserConnections(String userId, String reason) {
    conversationService.kickUserConnections(userId, reason);
  }

  @Override
  public java.util.Optional<ConversationRef> visibleConversation(String id, String user) {
    return conversationService.visibleConversation(id, user);
  }
}
