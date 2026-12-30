package com.cimi.teams.im.application;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.cimi.teams.im.api.LinkMessageToTaskCommand;
import com.cimi.teams.im.api.MentionInput;
import com.cimi.teams.im.api.MessageCreatedEvent;
import com.cimi.teams.im.api.MessageDto;
import com.cimi.teams.im.api.MessageMentionDto;
import com.cimi.teams.im.api.MessagePageDto;
import com.cimi.teams.im.api.MessageRecalledEvent;
import com.cimi.teams.im.api.MessageTaskLinkDto;
import com.cimi.teams.im.api.ParticipationMode;
import com.cimi.teams.im.api.SendMessageCommand;
import com.cimi.teams.im.api.SendSystemOrCardCommand;
import com.cimi.teams.im.domain.CausationType;
import com.cimi.teams.im.domain.ConversationMemberStatus;
import com.cimi.teams.im.domain.ConversationStatus;
import com.cimi.teams.im.domain.ConversationType;
import com.cimi.teams.im.domain.HistoryVisibility;
import com.cimi.teams.im.domain.ImDomainRules;
import com.cimi.teams.im.domain.InteractionMode;
import com.cimi.teams.im.domain.MentionTargetType;
import com.cimi.teams.im.domain.MessageStatus;
import com.cimi.teams.im.domain.MessageTaskLinkType;
import com.cimi.teams.im.domain.MessageType;
import com.cimi.teams.im.domain.SenderType;
import com.cimi.teams.im.domain.UnreadCalculator;
import com.cimi.teams.im.infrastructure.ConversationEntity;
import com.cimi.teams.im.infrastructure.ConversationMapper;
import com.cimi.teams.im.infrastructure.ConversationMemberEntity;
import com.cimi.teams.im.infrastructure.ConversationMemberMapper;
import com.cimi.teams.im.infrastructure.MessageEntity;
import com.cimi.teams.im.infrastructure.MessageMapper;
import com.cimi.teams.im.infrastructure.MessageMentionEntity;
import com.cimi.teams.im.infrastructure.MessageMentionMapper;
import com.cimi.teams.im.infrastructure.MessageSendDedupEntity;
import com.cimi.teams.im.infrastructure.MessageSendDedupMapper;
import com.cimi.teams.im.infrastructure.MessageTaskLinkEntity;
import com.cimi.teams.im.infrastructure.MessageTaskLinkMapper;
import com.cimi.teams.im.infrastructure.ReadCursorEntity;
import com.cimi.teams.im.infrastructure.ReadCursorMapper;
import com.cimi.teams.im.infrastructure.WsSessionPushPort;
import com.cimi.teams.org.api.OrgFacade;
import com.cimi.teams.org.api.TeamMemberDto;
import com.cimi.teams.platform.core.error.BizException;
import com.cimi.teams.platform.core.error.CommonErrorCode;
import com.cimi.teams.platform.core.error.TeamsErrorCode;
import com.cimi.teams.platform.core.id.IdGenerator;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

/**
 * 消息发送、幂等去重、结构化 @ 提及、撤回墓碑、历史分页与任务关联应用服务（IM-020~028、030、035）。
 *
 * <p>严格落实：
 *
 * <ul>
 *   <li>R2：{@code afterSeq} 与默认模式返回 {@code nextSeq} 并跨越过滤空洞推进；{@code beforeSeq} 模式 {@code
 *       nextSeq=null}。
 *   <li>R3：{@code client_msg_id} 幂等去重；跨会话复用抛出 409 {@code COMMON_4092}。
 *   <li>R4：撤回同事务追加占新 {@code seq} 的 {@code SYSTEM/ASIDE} {@code MESSAGE_RECALLED} 墓碑消息。
 *   <li>R8：{@code im_message_mention} 写入冗余 {@code seq}。
 *   <li>R9：发消息同事务将发送者已读游标推进至 {@code GREATEST(old, seq)}。
 *   <li>R10：写入时捕获会话 {@code agents_can_read} 快照到 {@code im_message.agent_readable}。
 *   <li>R12：消息与任务关联支持 {@code SOURCE} / {@code RELATED} / {@code CARD}。
 * </ul>
 */
@Service
public class ImMessageService {

  private static final ZoneId SHANGHAI_ZONE = ZoneId.of("Asia/Shanghai");
  private static final String VISIBILITY_CONVERSATION = "CONVERSATION";
  private static final TypeReference<Map<String, Object>> MAP_TYPE = new TypeReference<>() {};
  private static final TypeReference<List<String>> STRING_LIST_TYPE = new TypeReference<>() {};

  private final ConversationMapper conversationMapper;
  private final ConversationMemberMapper memberMapper;
  private final MessageMapper messageMapper;
  private final MessageSendDedupMapper dedupMapper;
  private final MessageMentionMapper mentionMapper;
  private final ReadCursorMapper readCursorMapper;
  private final MessageTaskLinkMapper taskLinkMapper;
  private final OrgFacade orgFacade;
  private final ApplicationEventPublisher eventPublisher;
  private final ObjectProvider<WsSessionPushPort> wsPushPortProvider;
  private final WsSessionPushPort directWsPushPort;
  private final ObjectMapper objectMapper;

  /**
   * Spring 自动装配构造器（延迟解析 {@link WsSessionPushPort} 避免循环依赖）。
   *
   * @param conversationMapper 会话 Mapper
   * @param memberMapper 会话成员 Mapper
   * @param messageMapper 消息 Mapper
   * @param dedupMapper 发送去重 Mapper
   * @param mentionMapper 提及 Mapper
   * @param readCursorMapper 已读游标 Mapper
   * @param taskLinkMapper 任务关联 Mapper
   * @param orgFacade 团队门面
   * @param eventPublisher Spring 领域事件发布器
   * @param wsPushPortProvider 可选 WebSocket 推送端口
   * @param objectMapperProvider 可选 Jackson 3 ObjectMapper
   */
  @Autowired
  public ImMessageService(
      ConversationMapper conversationMapper,
      ConversationMemberMapper memberMapper,
      MessageMapper messageMapper,
      MessageSendDedupMapper dedupMapper,
      MessageMentionMapper mentionMapper,
      ReadCursorMapper readCursorMapper,
      MessageTaskLinkMapper taskLinkMapper,
      OrgFacade orgFacade,
      ApplicationEventPublisher eventPublisher,
      ObjectProvider<WsSessionPushPort> wsPushPortProvider,
      ObjectProvider<ObjectMapper> objectMapperProvider) {
    this.conversationMapper =
        Objects.requireNonNull(conversationMapper, "conversationMapper must not be null");
    this.memberMapper = Objects.requireNonNull(memberMapper, "memberMapper must not be null");
    this.messageMapper = Objects.requireNonNull(messageMapper, "messageMapper must not be null");
    this.dedupMapper = Objects.requireNonNull(dedupMapper, "dedupMapper must not be null");
    this.mentionMapper = Objects.requireNonNull(mentionMapper, "mentionMapper must not be null");
    this.readCursorMapper =
        Objects.requireNonNull(readCursorMapper, "readCursorMapper must not be null");
    this.taskLinkMapper = Objects.requireNonNull(taskLinkMapper, "taskLinkMapper must not be null");
    this.orgFacade = Objects.requireNonNull(orgFacade, "orgFacade must not be null");
    this.eventPublisher = Objects.requireNonNull(eventPublisher, "eventPublisher must not be null");
    this.wsPushPortProvider = wsPushPortProvider;
    this.directWsPushPort = null;
    this.objectMapper = objectMapperProvider.getIfAvailable(() -> JsonMapper.builder().build());
  }

  /**
   * 单元测试友好构造器。
   *
   * @param conversationMapper 会话 Mapper
   * @param memberMapper 会话成员 Mapper
   * @param messageMapper 消息 Mapper
   * @param dedupMapper 发送去重 Mapper
   * @param mentionMapper 提及 Mapper
   * @param readCursorMapper 已读游标 Mapper
   * @param taskLinkMapper 任务关联 Mapper
   * @param orgFacade 团队门面
   * @param eventPublisher 领域事件发布器
   * @param wsPushPort WebSocket 推送端口（可为 {@code null}）
   * @param objectMapper Jackson 3 ObjectMapper
   */
  public ImMessageService(
      ConversationMapper conversationMapper,
      ConversationMemberMapper memberMapper,
      MessageMapper messageMapper,
      MessageSendDedupMapper dedupMapper,
      MessageMentionMapper mentionMapper,
      ReadCursorMapper readCursorMapper,
      MessageTaskLinkMapper taskLinkMapper,
      OrgFacade orgFacade,
      ApplicationEventPublisher eventPublisher,
      WsSessionPushPort wsPushPort,
      ObjectMapper objectMapper) {
    this.conversationMapper =
        Objects.requireNonNull(conversationMapper, "conversationMapper must not be null");
    this.memberMapper = Objects.requireNonNull(memberMapper, "memberMapper must not be null");
    this.messageMapper = Objects.requireNonNull(messageMapper, "messageMapper must not be null");
    this.dedupMapper = Objects.requireNonNull(dedupMapper, "dedupMapper must not be null");
    this.mentionMapper = Objects.requireNonNull(mentionMapper, "mentionMapper must not be null");
    this.readCursorMapper =
        Objects.requireNonNull(readCursorMapper, "readCursorMapper must not be null");
    this.taskLinkMapper = Objects.requireNonNull(taskLinkMapper, "taskLinkMapper must not be null");
    this.orgFacade = Objects.requireNonNull(orgFacade, "orgFacade must not be null");
    this.eventPublisher = Objects.requireNonNull(eventPublisher, "eventPublisher must not be null");
    this.wsPushPortProvider = null;
    this.directWsPushPort = wsPushPort;
    this.objectMapper = Objects.requireNonNull(objectMapper, "objectMapper must not be null");
  }

  private WsSessionPushPort wsPushPort() {
    if (directWsPushPort != null) {
      return directWsPushPort;
    }
    return wsPushPortProvider == null ? null : wsPushPortProvider.getIfAvailable();
  }

  /**
   * 发送普通/Markdown/文件/图片/Agent 输出消息（IM-020~023 / R3 / R8 / R9 / R10 / R28）。
   *
   * @param command 发送消息命令
   * @return 落库后的消息 DTO
   */
  @Transactional(rollbackFor = Exception.class)
  public MessageDto sendMessage(SendMessageCommand command) {
    Objects.requireNonNull(command, "command must not be null");
    ConversationEntity conv = requireConversation(command.conversationId());
    if (ConversationStatus.ARCHIVED.name().equals(conv.getStatus())) {
      throw new BizException(TeamsErrorCode.IM_4032);
    }

    ConversationMemberEntity senderMember =
        requireActiveMemberByMemberId(command.conversationId(), command.senderMemberId());

    SenderType senderType = SenderType.parse(command.senderType());
    if (senderType == SenderType.HUMAN) {
      orgFacade.requireContributor(conv.getTeamId(), senderMember.getUserId());
    }
    if (Boolean.TRUE.equals(conv.getAdminsOnly())
        && orgFacade
            .findMemberById(conv.getTeamId(), senderMember.getTeamMemberId())
            .filter(
                m ->
                    "ACTIVE".equals(m.status())
                        && ("OWNER".equals(m.teamRole()) || "ADMIN".equals(m.teamRole())))
            .isEmpty()) throw new BizException(TeamsErrorCode.IM_4031);
    if (SenderType.AGENT == senderType
        && Boolean.FALSE.equals(conv.getAgentInitiation())
        && !validReply(command)) throw new BizException(TeamsErrorCode.IM_4031);
    MessageType messageType = MessageType.parse(command.type());
    ConversationType convType = ConversationType.parse(conv.getType());
    InteractionMode interactionMode =
        ImDomainRules.resolveInteractionMode(
            convType, InteractionMode.parseOrDefault(command.interactionMode()));

    if (command.content() != null)
      ParticipationMode.parse(command.content().get("participationMode"));
    String resolvedText = extractContentText(command.contentText(), command.content());
    if (messageType == MessageType.TEXT || messageType == MessageType.MARKDOWN) {
      ImDomainRules.validateTextContent(resolvedText);
    }

    String clientMsgId = resolveClientMsgId(command, senderType, resolvedText);
    if (clientMsgId != null) {
      dedupMapper.lockSend("im.send/" + senderMember.getTeamMemberId() + "/" + clientMsgId);
      MessageSendDedupEntity existingDedup =
          dedupMapper.selectOne(
              new LambdaQueryWrapper<MessageSendDedupEntity>()
                  .eq(MessageSendDedupEntity::getSenderMemberId, senderMember.getTeamMemberId())
                  .eq(MessageSendDedupEntity::getClientMsgId, clientMsgId)
                  .last("LIMIT 1"));
      if (existingDedup != null) {
        if (!command.conversationId().equals(existingDedup.getConversationId())) {
          // R3: clientMsgId 跨会话复用返回 409 COMMON_4092
          throw new BizException(CommonErrorCode.COMMON_4092, "clientMsgId 已被其他会话使用");
        }
        MessageEntity existingMsg = messageMapper.selectById(existingDedup.getMessageId());
        if (existingMsg != null) {
          return toDto(existingMsg, loadMentions(existingMsg.getId()));
        }
      }
    }

    List<ResolvedMention> resolvedMentions =
        resolveMentions(conv.getTeamId(), command.conversationId(), command.mentions());

    long allocatedSeq = allocateNextSeq(command.conversationId());
    boolean agentReadableSnapshot =
        Boolean.TRUE.equals(conv.getAgentsCanRead()) && interactionMode != InteractionMode.ASIDE;
    LocalDateTime now = nowShanghai();

    MessageEntity entity = new MessageEntity();
    entity.setId(IdGenerator.nextId());
    entity.setConversationId(command.conversationId());
    entity.setSeq(allocatedSeq);
    entity.setSenderMemberId(senderMember.getTeamMemberId());
    entity.setSenderType(senderType.name());
    entity.setType(messageType.name());
    entity.setInteractionMode(interactionMode.name());
    entity.setVisibilityScope(VISIBILITY_CONVERSATION);
    entity.setAgentReadable(agentReadableSnapshot);
    entity.setClassifications("[]");
    entity.setContextRefs(serializeNullable(command.contextRefs()));
    entity.setContent(serializeOrEmptyObject(command.content()));
    entity.setContentText(resolvedText);
    entity.setReplyToMessageId(command.replyToMessageId());
    CausationType causationType = CausationType.parseNullable(command.causationType());
    entity.setCausationType(causationType == null ? null : causationType.name());
    entity.setCausationId(command.causationId());
    entity.setChainDepth(Math.max(0, command.chainDepth()));
    entity.setActivationId(command.activationId());
    entity.setDraftId(command.draftId());
    entity.setAttempt(command.attempt());
    entity.setInterrupted(command.interrupted());
    entity.setStatus(MessageStatus.NORMAL.name());
    entity.setCreateTime(now);
    messageMapper.insert(entity);

    if (clientMsgId != null) {
      MessageSendDedupEntity dedup = new MessageSendDedupEntity();
      dedup.setId(IdGenerator.nextId());
      dedup.setSenderMemberId(senderMember.getTeamMemberId());
      dedup.setClientMsgId(clientMsgId);
      dedup.setMessageId(entity.getId());
      dedup.setSeq(allocatedSeq);
      dedup.setConversationId(command.conversationId());
      dedupMapper.insert(dedup);
    }

    List<MessageMentionDto> mentionDtos = new ArrayList<>(resolvedMentions.size());
    for (ResolvedMention rm : resolvedMentions) {
      MessageMentionEntity mentionEntity = new MessageMentionEntity();
      mentionEntity.setId(IdGenerator.nextId());
      mentionEntity.setMessageId(entity.getId());
      mentionEntity.setConversationId(command.conversationId());
      mentionEntity.setSeq(allocatedSeq);
      mentionEntity.setTargetType(rm.targetType().name());
      mentionEntity.setTargetMemberId(rm.targetMemberId());
      mentionEntity.setTargetUserId(rm.targetUserId());
      mentionMapper.insert(mentionEntity);
      mentionDtos.add(toMentionDto(mentionEntity));
    }

    updateConversationSummary(conv, entity.getId(), now, ImDomainRules.buildPreview(resolvedText));
    advanceSenderReadCursor(
        command.conversationId(), senderMember.getTeamMemberId(), allocatedSeq, now);

    MessageDto dto = toDto(entity, mentionDtos);
    eventPublisher.publishEvent(
        MessageCreatedEvent.of(
            command.conversationId(),
            conv.getTeamId(),
            entity.getId(),
            allocatedSeq,
            senderMember.getTeamMemberId(),
            senderType.name(),
            messageType.name(),
            interactionMode.name(),
            agentReadableSnapshot,
            mentionDtos,
            entity.getChainDepth(),
            entity.getReplyToMessageId(),
            resolvedText));

    broadcastNewMessage(command.conversationId(), dto);
    return dto;
  }

  /**
   * 供登录真人通过 REST 接口发送消息（自动解析当前用户在会话中的 {@code teamMemberId}）。
   *
   * @param conversationId 会话 ID
   * @param userId 当前登录用户 ID
   * @param clientMsgId 客户端幂等键
   * @param type 消息类型
   * @param interactionMode 交互意图
   * @param content 结构化内容体
   * @param mentions 结构化提及列表
   * @param replyToMessageId 回复消息 ID
   * @param contextRefs 显式上下文引用
   * @return 发送后的消息 DTO
   */
  @Transactional(rollbackFor = Exception.class)
  public MessageDto sendHumanMessage(
      String conversationId,
      String userId,
      String clientMsgId,
      String type,
      String interactionMode,
      Map<String, Object> content,
      List<MentionInput> mentions,
      String replyToMessageId,
      Map<String, Object> contextRefs) {
    ConversationMemberEntity member = requireActiveMemberByUser(conversationId, userId);
    return sendMessage(
        new SendMessageCommand(
            conversationId,
            clientMsgId,
            member.getTeamMemberId(),
            SenderType.HUMAN.name(),
            type,
            interactionMode,
            content,
            null,
            mentions,
            replyToMessageId,
            contextRefs,
            CausationType.USER.name(),
            userId,
            0,
            null,
            null,
            null,
            false));
  }

  /**
   * 发送系统消息或结构化卡片消息（IM-024 / IM-025 / R12）。
   *
   * @param command 系统或卡片消息命令
   * @return 落库后的消息 DTO
   */
  @Transactional(rollbackFor = Exception.class)
  public MessageDto sendSystemOrCardMessage(SendSystemOrCardCommand command) {
    Objects.requireNonNull(command, "command must not be null");
    MessageType messageType = MessageType.parse(command.type());
    if (messageType != MessageType.SYSTEM && messageType != MessageType.CARD) {
      throw new BizException(CommonErrorCode.COMMON_4000, "仅允许发送 SYSTEM 或 CARD 消息");
    }

    return appendGenerated(command, messageType, SenderType.SYSTEM);
  }

  @Transactional(rollbackFor = Exception.class)
  public void replyFast(String conversationId, String questionId, String text) {
    var question = messageMapper.selectById(questionId);
    if (question == null
        || !conversationId.equals(question.getConversationId())
        || !"HUMAN".equals(question.getSenderType())
        || !"NORMAL".equals(question.getStatus())) return;
    appendGenerated(
        new SendSystemOrCardCommand(
            conversationId,
            "TEXT",
            "NORMAL",
            Map.of("text", text),
            text,
            "FAST_PATH",
            questionId,
            null),
        MessageType.TEXT,
        SenderType.ASSISTANT);
  }

  private MessageDto appendGenerated(
      SendSystemOrCardCommand command, MessageType messageType, SenderType sender) {
    ConversationEntity conv = requireConversation(command.conversationId());
    InteractionMode mode =
        command.interactionMode() == null || command.interactionMode().isBlank()
            ? (messageType == MessageType.SYSTEM ? InteractionMode.ASIDE : InteractionMode.NORMAL)
            : InteractionMode.parseOrDefault(command.interactionMode());

    long allocatedSeq = allocateNextSeq(command.conversationId());
    LocalDateTime now = nowShanghai();
    String text = extractContentText(command.contentText(), command.content());

    MessageEntity entity = new MessageEntity();
    entity.setId(IdGenerator.nextId());
    entity.setConversationId(command.conversationId());
    entity.setSeq(allocatedSeq);
    entity.setSenderMemberId(null);
    entity.setSenderType(sender.name());
    if (sender == SenderType.ASSISTANT) entity.setReplyToMessageId(command.causationId());
    entity.setType(messageType.name());
    entity.setInteractionMode(mode.name());
    entity.setVisibilityScope(VISIBILITY_CONVERSATION);
    entity.setAgentReadable(Boolean.TRUE.equals(conv.getAgentsCanRead()));
    entity.setClassifications("[]");
    entity.setContent(serializeOrEmptyObject(command.content()));
    entity.setContentText(text);
    CausationType causationType = CausationType.parseNullable(command.causationType());
    entity.setCausationType(
        causationType == null ? CausationType.SYSTEM.name() : causationType.name());
    entity.setCausationId(command.causationId());
    entity.setChainDepth(0);
    entity.setInterrupted(false);
    entity.setStatus(MessageStatus.NORMAL.name());
    entity.setCreateTime(now);
    messageMapper.insert(entity);

    if (messageType == MessageType.CARD
        && command.linkedTaskId() != null
        && !command.linkedTaskId().isBlank()) {
      // R12: 任务卡片同事务写入 link_type=CARD
      insertTaskLink(
          entity.getId(),
          command.conversationId(),
          command.linkedTaskId(),
          MessageTaskLinkType.CARD,
          List.of());
    }

    updateConversationSummary(conv, entity.getId(), now, ImDomainRules.buildPreview(text));
    MessageDto dto = toDto(entity, List.of());
    if (sender == SenderType.ASSISTANT)
      eventPublisher.publishEvent(
          MessageCreatedEvent.of(
              command.conversationId(),
              conv.getTeamId(),
              entity.getId(),
              allocatedSeq,
              null,
              sender.name(),
              messageType.name(),
              mode.name(),
              Boolean.TRUE.equals(conv.getAgentsCanRead()),
              List.of(),
              0,
              command.causationId(),
              text));
    broadcastNewMessage(command.conversationId(), dto);
    return dto;
  }

  /**
   * 撤回消息并在同事务追加占新 {@code seq} 的 {@code SYSTEM/ASIDE} {@code MESSAGE_RECALLED} 墓碑消息（IM-030 / R4）。
   *
   * @param messageId 原消息 ID
   * @param operatorUserId 操作人用户 ID
   * @param adminBypass 是否为团队管理员绕过撤回时间窗口
   * @return 撤回后的原消息 DTO
   */
  @Transactional(rollbackFor = Exception.class)
  public MessageDto recallMessage(String messageId, String operatorUserId, boolean adminBypass) {
    MessageEntity original = messageMapper.selectById(messageId);
    if (original == null) {
      throw new BizException(CommonErrorCode.COMMON_4040, "消息不存在");
    }
    ConversationEntity conv = requireConversation(original.getConversationId());
    if (!adminBypass) {
      ConversationMemberEntity caller =
          requireActiveMemberByUser(original.getConversationId(), operatorUserId);
      if (!Objects.equals(caller.getTeamMemberId(), original.getSenderMemberId())) {
        throw new BizException(CommonErrorCode.COMMON_4030, "仅发送者或团队管理员可撤回消息");
      }
    }

    if (MessageStatus.RECALLED.name().equals(original.getStatus())) {
      return toDto(original, loadMentions(original.getId()));
    }

    LocalDateTime now = nowShanghai();
    ImDomainRules.assertWithinRecallWindow(
        original.getCreateTime() == null ? now : original.getCreateTime(), now, adminBypass);

    original.setStatus(MessageStatus.RECALLED.name());
    original.setRecalledAt(now);
    original.setRecalledBy(operatorUserId);
    messageMapper.updateById(original);

    // R4: 同事务追加占新 seq 的 SYSTEM / ASIDE 墓碑消息，确保断线补齐必达
    long tombstoneSeq = allocateNextSeq(original.getConversationId());
    Map<String, Object> tombstoneContent = new LinkedHashMap<>();
    tombstoneContent.put("event", ImDomainRules.TOMBSTONE_EVENT_MESSAGE_RECALLED);
    tombstoneContent.put("params", Map.of("messageId", original.getId(), "seq", original.getSeq()));

    MessageEntity tombstone = new MessageEntity();
    tombstone.setId(IdGenerator.nextId());
    tombstone.setConversationId(original.getConversationId());
    tombstone.setSeq(tombstoneSeq);
    tombstone.setSenderMemberId(null);
    tombstone.setSenderType(SenderType.SYSTEM.name());
    tombstone.setType(MessageType.SYSTEM.name());
    tombstone.setInteractionMode(InteractionMode.ASIDE.name());
    tombstone.setVisibilityScope(VISIBILITY_CONVERSATION);
    tombstone.setAgentReadable(false);
    tombstone.setClassifications("[]");
    tombstone.setContent(serializeOrEmptyObject(tombstoneContent));
    tombstone.setContentText(ImDomainRules.RECALLED_PREVIEW_TEXT);
    tombstone.setCausationType(CausationType.MESSAGE.name());
    tombstone.setCausationId(original.getId());
    tombstone.setChainDepth(0);
    tombstone.setInterrupted(false);
    tombstone.setStatus(MessageStatus.NORMAL.name());
    tombstone.setCreateTime(now);
    messageMapper.insert(tombstone);

    if (original.getId().equals(conv.getLastMessageId())) {
      conv.setLastSeq(null);
      conv.setLastMessagePreview(ImDomainRules.RECALLED_PREVIEW_TEXT);
      conversationMapper.updateById(conv);
    }

    eventPublisher.publishEvent(
        MessageRecalledEvent.of(
            original.getConversationId(),
            original.getId(),
            original.getSeq(),
            tombstone.getId(),
            tombstoneSeq,
            operatorUserId));

    WsSessionPushPort pushPort = wsPushPort();
    if (pushPort != null) {
      Map<String, Object> pushPayload = new LinkedHashMap<>();
      pushPayload.put("event", "RECALLED");
      pushPayload.put("messageId", original.getId());
      pushPayload.put("seq", original.getSeq());
      pushPort.broadcastToConversation(original.getConversationId(), "PUSH", pushPayload);
    }

    return toDto(original, loadMentions(original.getId()));
  }

  /**
   * 按 {@code afterSeq} / {@code beforeSeq} / 默认最新拉取会话消息（IM-026 / IM-028 / R2）。
   *
   * @param conversationId 会话 ID
   * @param userId 当前用户 ID
   * @param afterSeq 增量起始序号（不含）
   * @param beforeSeq 历史向上翻页序号（不含）
   * @param limit 单页条数（默认 50，最大 200）
   * @return 消息分页结果
   */
  public MessagePageDto listMessages(
      String conversationId, String userId, Long afterSeq, Long beforeSeq, Integer limit) {
    ConversationEntity conv = requireConversation(conversationId);
    ConversationMemberEntity member = requireActiveMemberByUser(conversationId, userId);
    int pageLimit = ImDomainRules.normalizePageLimit(limit);
    long serverLastSeq = safeSeq(conv.getLastSeq());
    long minVisibleSeq =
        UnreadCalculator.effectiveMinVisibleSeq(
            HistoryVisibility.parse(conv.getHistoryVisibility()), safeSeq(member.getJoinedSeq()));

    if (afterSeq != null) {
      return withOwnReceipts(
          member, readAfterSeqInternal(conv, afterSeq, minVisibleSeq, pageLimit, false));
    }
    if (beforeSeq != null) {
      // R2: beforeSeq 模式倒序返回且 nextSeq=null
      List<MessageEntity> raw =
          messageMapper.selectList(
              new LambdaQueryWrapper<MessageEntity>()
                  .eq(MessageEntity::getConversationId, conversationId)
                  .lt(MessageEntity::getSeq, beforeSeq)
                  .ge(MessageEntity::getSeq, minVisibleSeq)
                  .orderByDesc(MessageEntity::getSeq)
                  .last("LIMIT " + (pageLimit + 1)));
      boolean hasMore = raw.size() > pageLimit;
      List<MessageEntity> pageRows = hasMore ? raw.subList(0, pageLimit) : raw;
      List<MessageDto> items =
          pageRows.stream().map(e -> toDto(e, loadMentions(e.getId()))).toList();
      return withOwnReceipts(member, new MessagePageDto(items, null, hasMore, serverLastSeq));
    }

    // 默认模式：拉取最新 pageLimit 条（升序展示），nextSeq 推进至已扫描最大 seq
    List<MessageEntity> latestDesc =
        messageMapper.selectList(
            new LambdaQueryWrapper<MessageEntity>()
                .eq(MessageEntity::getConversationId, conversationId)
                .ge(MessageEntity::getSeq, minVisibleSeq)
                .orderByDesc(MessageEntity::getSeq)
                .last("LIMIT " + (pageLimit + 1)));
    boolean hasMore = latestDesc.size() > pageLimit;
    List<MessageEntity> pageRows =
        new ArrayList<>(hasMore ? latestDesc.subList(0, pageLimit) : latestDesc);
    Collections.reverse(pageRows);
    List<MessageDto> items = pageRows.stream().map(e -> toDto(e, loadMentions(e.getId()))).toList();
    long nextSeq = pageRows.isEmpty() ? serverLastSeq : pageRows.get(pageRows.size() - 1).getSeq();
    return withOwnReceipts(member, new MessagePageDto(items, nextSeq, hasMore, serverLastSeq));
  }

  // Match optimistic sends after a reload. Only the sender can read their own visible receipts.
  private MessagePageDto withOwnReceipts(ConversationMemberEntity member, MessagePageDto page) {
    String sender = member.getTeamMemberId();
    if (sender == null || sender.isBlank()) return page;
    var ids =
        page.items().stream()
            .filter(
                item -> sender.equals(item.senderMemberId()) && "HUMAN".equals(item.senderType()))
            .map(MessageDto::id)
            .toList();
    if (ids.isEmpty()) return page;
    var receipts = new LinkedHashMap<String, String>();
    for (var row :
        dedupMapper.selectList(
            new LambdaQueryWrapper<MessageSendDedupEntity>()
                .select(
                    MessageSendDedupEntity::getMessageId, MessageSendDedupEntity::getClientMsgId)
                .eq(MessageSendDedupEntity::getConversationId, member.getConversationId())
                .eq(MessageSendDedupEntity::getSenderMemberId, sender)
                .in(MessageSendDedupEntity::getMessageId, ids))) {
      receipts.put(row.getMessageId(), row.getClientMsgId());
    }
    return new MessagePageDto(
        page.items(), page.nextSeq(), page.hasMore(), page.lastSeq(), Map.copyOf(receipts));
  }

  /**
   * 供内部模块（{@link com.cimi.teams.im.api.ImFacade} / WebSocket {@code SYNC}）按 {@code afterSeq}
   * 读取增量消息（R2 / R10）。
   *
   * @param conversationId 会话 ID
   * @param afterSeq 起始序号（不含）
   * @param limit 单页条数上限
   * @param agentView 是否以 Agent 上下文视角跳过 {@code agent_readable=false} 消息（R10）
   * @return 消息分页结果
   */
  public MessagePageDto readMessagesAfterSeq(
      String conversationId, long afterSeq, int limit, boolean agentView) {
    ConversationEntity conv = requireConversation(conversationId);
    int pageLimit = ImDomainRules.normalizePageLimit(limit);
    return readAfterSeqInternal(conv, afterSeq, 0L, pageLimit, agentView);
  }

  /**
   * 获取单条消息详情（IM-026）。
   *
   * @param conversationId 会话 ID
   * @param messageId 消息 ID
   * @param userId 当前用户 ID
   * @return 消息 DTO
   */
  public MessageDto getMessage(String conversationId, String messageId, String userId) {
    ConversationEntity conv = requireConversation(conversationId);
    ConversationMemberEntity member = requireActiveMemberByUser(conversationId, userId);
    MessageEntity entity = messageMapper.selectById(messageId);
    if (entity == null || !conversationId.equals(entity.getConversationId())) {
      throw new BizException(CommonErrorCode.COMMON_4040, "消息不存在");
    }
    long minVisibleSeq =
        UnreadCalculator.effectiveMinVisibleSeq(
            HistoryVisibility.parse(conv.getHistoryVisibility()), safeSeq(member.getJoinedSeq()));
    if (entity.getSeq() < minVisibleSeq) {
      throw new BizException(CommonErrorCode.COMMON_4040, "消息不存在");
    }
    return toDto(entity, loadMentions(entity.getId()));
  }

  /**
   * 以某条消息 {@code seq} 为中心拉取上下文消息（SR-004）。
   *
   * @param conversationId 会话 ID
   * @param centerSeq 中心序号
   * @param before 向前条数
   * @param after 向后条数
   * @param userId 当前用户 ID
   * @return 升序排列的上下文消息列表
   */
  public List<MessageDto> listMessagesAround(
      String conversationId, long centerSeq, int before, int after, String userId) {
    ConversationEntity conv = requireConversation(conversationId);
    ConversationMemberEntity member = requireActiveMemberByUser(conversationId, userId);
    long minVisibleSeq =
        UnreadCalculator.effectiveMinVisibleSeq(
            HistoryVisibility.parse(conv.getHistoryVisibility()), safeSeq(member.getJoinedSeq()));
    int safeBefore = Math.min(Math.max(before, 0), ImDomainRules.MAX_PAGE_LIMIT);
    int safeAfter = Math.min(Math.max(after, 0), ImDomainRules.MAX_PAGE_LIMIT);

    List<MessageEntity> beforeRows =
        messageMapper.selectList(
            new LambdaQueryWrapper<MessageEntity>()
                .eq(MessageEntity::getConversationId, conversationId)
                .le(MessageEntity::getSeq, centerSeq)
                .ge(MessageEntity::getSeq, minVisibleSeq)
                .orderByDesc(MessageEntity::getSeq)
                .last("LIMIT " + (safeBefore + 1)));
    Collections.reverse(beforeRows);

    List<MessageEntity> afterRows =
        safeAfter == 0
            ? List.of()
            : messageMapper.selectList(
                new LambdaQueryWrapper<MessageEntity>()
                    .eq(MessageEntity::getConversationId, conversationId)
                    .gt(MessageEntity::getSeq, centerSeq)
                    .orderByAsc(MessageEntity::getSeq)
                    .last("LIMIT " + safeAfter));

    List<MessageEntity> combined = new ArrayList<>(beforeRows.size() + afterRows.size());
    combined.addAll(beforeRows);
    combined.addAll(afterRows);
    return combined.stream().map(e -> toDto(e, loadMentions(e.getId()))).toList();
  }

  /**
   * 建立消息与任务的关联（IM-035 / TK-013 / R12）。
   *
   * @param command 关联命令
   * @return 关联记录 DTO
   */
  @Transactional(rollbackFor = Exception.class)
  public MessageTaskLinkDto linkMessageToTask(LinkMessageToTaskCommand command) {
    Objects.requireNonNull(command, "command must not be null");
    MessageTaskLinkType linkType = MessageTaskLinkType.parse(command.linkType());
    MessageTaskLinkEntity existing =
        taskLinkMapper.selectOne(
            new LambdaQueryWrapper<MessageTaskLinkEntity>()
                .eq(MessageTaskLinkEntity::getMessageId, command.messageId())
                .eq(MessageTaskLinkEntity::getTaskId, command.taskId())
                .last("LIMIT 1"));
    if (existing != null) {
      return toTaskLinkDto(existing);
    }
    MessageTaskLinkEntity entity =
        insertTaskLink(
            command.messageId(),
            command.conversationId(),
            command.taskId(),
            linkType,
            command.fileIds());
    return toTaskLinkDto(entity);
  }

  /**
   * 跨会话查询「@我」的结构化提及列表（PW-004 / R8）。
   *
   * @param userId 当前用户 ID
   * @param unreadOnly 是否仅返回未读的 @我
   * @param limit 条数上限
   * @return 提及记录列表
   */
  public List<MessageMentionDto> listMyMentions(String userId, boolean unreadOnly, Integer limit) {
    int pageLimit = ImDomainRules.normalizePageLimit(limit);
    List<MessageMentionEntity> mentions =
        mentionMapper.selectList(
            new LambdaQueryWrapper<MessageMentionEntity>()
                .eq(MessageMentionEntity::getTargetUserId, userId)
                .orderByDesc(MessageMentionEntity::getCreateTime)
                .last("LIMIT " + pageLimit));
    if (!unreadOnly) {
      return mentions.stream().map(this::toMentionDto).toList();
    }
    List<MessageMentionDto> unread = new ArrayList<>();
    for (MessageMentionEntity m : mentions) {
      ConversationMemberEntity membership =
          memberMapper.selectOne(
              new LambdaQueryWrapper<ConversationMemberEntity>()
                  .eq(ConversationMemberEntity::getConversationId, m.getConversationId())
                  .eq(ConversationMemberEntity::getUserId, userId)
                  .eq(ConversationMemberEntity::getStatus, ConversationMemberStatus.ACTIVE.name())
                  .last("LIMIT 1"));
      if (membership == null) {
        continue;
      }
      ReadCursorEntity cursor =
          readCursorMapper.selectOne(
              new LambdaQueryWrapper<ReadCursorEntity>()
                  .eq(ReadCursorEntity::getConversationId, m.getConversationId())
                  .eq(ReadCursorEntity::getTeamMemberId, membership.getTeamMemberId())
                  .last("LIMIT 1"));
      long lastRead =
          cursor == null ? safeSeq(membership.getJoinedSeq()) : safeSeq(cursor.getLastReadSeq());
      if (m.getSeq() > lastRead) {
        unread.add(toMentionDto(m));
      }
    }
    return unread;
  }

  private MessagePageDto readAfterSeqInternal(
      ConversationEntity conv,
      long afterSeq,
      long minVisibleSeq,
      int pageLimit,
      boolean agentView) {
    long serverLastSeq = safeSeq(conv.getLastSeq());
    long lowerBoundExclusive = Math.max(afterSeq, minVisibleSeq - 1L);
    List<MessageEntity> raw =
        messageMapper.selectList(
            new LambdaQueryWrapper<MessageEntity>()
                .eq(MessageEntity::getConversationId, conv.getId())
                .gt(MessageEntity::getSeq, lowerBoundExclusive)
                .orderByAsc(MessageEntity::getSeq)
                .last("LIMIT " + (pageLimit + 1)));

    boolean hasMore = raw.size() > pageLimit;
    List<MessageEntity> scanned = hasMore ? raw.subList(0, pageLimit) : raw;

    // R2: nextSeq 始终推进至本次已扫描到的最大 seq（即使中间消息被过滤也推进，避免空洞死循环）
    long nextSeq =
        scanned.isEmpty()
            ? Math.max(afterSeq, serverLastSeq)
            : scanned.get(scanned.size() - 1).getSeq();

    List<MessageDto> visible = new ArrayList<>(scanned.size());
    for (MessageEntity entity : scanned) {
      if (agentView && !Boolean.TRUE.equals(entity.getAgentReadable())) {
        continue;
      }
      visible.add(toDto(entity, loadMentions(entity.getId())));
    }
    return new MessagePageDto(visible, nextSeq, hasMore, serverLastSeq);
  }

  private List<ResolvedMention> resolveMentions(
      String teamId, String conversationId, List<MentionInput> inputs) {
    if (inputs == null || inputs.isEmpty()) {
      return List.of();
    }
    List<ResolvedMention> result = new ArrayList<>(inputs.size());
    for (MentionInput input : inputs) {
      MentionTargetType targetType = MentionTargetType.parse(input.targetType());
      switch (targetType) {
        case MEMBER -> {
          if (input.memberId() == null || input.memberId().isBlank()) {
            throw new BizException(TeamsErrorCode.IM_4223);
          }
          ConversationMemberEntity target =
              memberMapper.selectOne(
                  new LambdaQueryWrapper<ConversationMemberEntity>()
                      .eq(ConversationMemberEntity::getConversationId, conversationId)
                      .eq(ConversationMemberEntity::getTeamMemberId, input.memberId())
                      .eq(
                          ConversationMemberEntity::getStatus,
                          ConversationMemberStatus.ACTIVE.name())
                      .last("LIMIT 1"));
          if (target == null) {
            throw new BizException(TeamsErrorCode.IM_4223);
          }
          result.add(
              new ResolvedMention(
                  MentionTargetType.MEMBER, target.getTeamMemberId(), target.getUserId()));
        }
        case LEADER -> {
          Optional<TeamMemberDto> leader = orgFacade.findLeaderMember(teamId);
          result.add(
              new ResolvedMention(
                  MentionTargetType.LEADER,
                  leader.map(TeamMemberDto::id).orElse(null),
                  leader.map(TeamMemberDto::userId).orElse(null)));
        }
        case ALL_HUMANS ->
            result.add(new ResolvedMention(MentionTargetType.ALL_HUMANS, null, null));
      }
    }
    return result;
  }

  private long allocateNextSeq(String conversationId) {
    Long nextSeq = conversationMapper.incrementAndGetLastSeq(conversationId);
    if (nextSeq == null) {
      throw new BizException(CommonErrorCode.COMMON_4040, "会话不存在");
    }
    return nextSeq;
  }

  private void updateConversationSummary(
      ConversationEntity conv, String messageId, LocalDateTime at, String preview) {
    conv.setLastSeq(null);
    conv.setLastMessageId(messageId);
    conv.setLastMessageAt(at);
    conv.setLastMessagePreview(preview);
    conversationMapper.updateById(conv);
  }

  private void advanceSenderReadCursor(
      String conversationId, String senderMemberId, long messageSeq, LocalDateTime now) {
    ReadCursorEntity cursor =
        readCursorMapper.selectOne(
            new LambdaQueryWrapper<ReadCursorEntity>()
                .eq(ReadCursorEntity::getConversationId, conversationId)
                .eq(ReadCursorEntity::getTeamMemberId, senderMemberId)
                .last("LIMIT 1"));
    if (cursor == null) {
      ReadCursorEntity created = new ReadCursorEntity();
      created.setId(IdGenerator.nextId());
      created.setConversationId(conversationId);
      created.setTeamMemberId(senderMemberId);
      created.setLastReadSeq(messageSeq);
      created.setLastReadAt(now);
      readCursorMapper.insert(created);
    } else {
      long advanced =
          UnreadCalculator.advanceSenderCursor(safeSeq(cursor.getLastReadSeq()), messageSeq);
      if (advanced != safeSeq(cursor.getLastReadSeq())) {
        cursor.setLastReadSeq(advanced);
        cursor.setLastReadAt(now);
        readCursorMapper.updateById(cursor);
      }
    }
  }

  private MessageTaskLinkEntity insertTaskLink(
      String messageId,
      String conversationId,
      String taskId,
      MessageTaskLinkType linkType,
      List<String> fileIds) {
    MessageTaskLinkEntity entity = new MessageTaskLinkEntity();
    entity.setId(IdGenerator.nextId());
    entity.setMessageId(messageId);
    entity.setConversationId(conversationId);
    entity.setTaskId(taskId);
    entity.setLinkType(linkType.name());
    entity.setFileIds(serializeNullable(fileIds == null ? List.of() : fileIds));
    entity.setCreateTime(nowShanghai());
    taskLinkMapper.insert(entity);
    return entity;
  }

  private void broadcastNewMessage(String conversationId, MessageDto dto) {
    WsSessionPushPort pushPort = wsPushPort();
    if (pushPort == null) {
      return;
    }
    Map<String, Object> payload = new LinkedHashMap<>();
    payload.put("event", "NEW");
    payload.put("message", dto);
    pushPort.broadcastToConversation(conversationId, "PUSH", payload);
  }

  private ConversationEntity requireConversation(String conversationId) {
    ConversationEntity conv = conversationMapper.selectById(conversationId);
    if (conv == null) {
      throw new BizException(CommonErrorCode.COMMON_4040, "会话不存在");
    }
    return conv;
  }

  private ConversationMemberEntity requireActiveMemberByUser(String conversationId, String userId) {
    ConversationMemberEntity member =
        memberMapper.selectOne(
            new LambdaQueryWrapper<ConversationMemberEntity>()
                .eq(ConversationMemberEntity::getConversationId, conversationId)
                .eq(ConversationMemberEntity::getUserId, userId)
                .eq(ConversationMemberEntity::getStatus, ConversationMemberStatus.ACTIVE.name())
                .last("LIMIT 1"));
    if (member == null) {
      throw new BizException(TeamsErrorCode.IM_4031);
    }
    return member;
  }

  private ConversationMemberEntity requireActiveMemberByMemberId(
      String conversationId, String teamMemberId) {
    ConversationMemberEntity member =
        memberMapper.selectOne(
            new LambdaQueryWrapper<ConversationMemberEntity>()
                .eq(ConversationMemberEntity::getConversationId, conversationId)
                .eq(ConversationMemberEntity::getTeamMemberId, teamMemberId)
                .eq(ConversationMemberEntity::getStatus, ConversationMemberStatus.ACTIVE.name())
                .last("LIMIT 1"));
    if (member == null) {
      throw new BizException(TeamsErrorCode.IM_4031);
    }
    return member;
  }

  private List<MessageMentionDto> loadMentions(String messageId) {
    List<MessageMentionEntity> list =
        mentionMapper.selectList(
            new LambdaQueryWrapper<MessageMentionEntity>()
                .eq(MessageMentionEntity::getMessageId, messageId));
    return list.stream().map(this::toMentionDto).toList();
  }

  private MessageMentionDto toMentionDto(MessageMentionEntity entity) {
    return new MessageMentionDto(
        entity.getId(),
        entity.getMessageId(),
        entity.getConversationId(),
        safeSeq(entity.getSeq()),
        entity.getTargetType(),
        entity.getTargetMemberId(),
        entity.getTargetUserId());
  }

  private MessageDto toDto(MessageEntity entity, List<MessageMentionDto> mentions) {
    return new MessageDto(
        entity.getId(),
        entity.getConversationId(),
        safeSeq(entity.getSeq()),
        entity.getSenderMemberId(),
        entity.getSenderType(),
        entity.getType(),
        entity.getInteractionMode(),
        entity.getVisibilityScope(),
        Boolean.TRUE.equals(entity.getAgentReadable()),
        deserializeMap(entity.getContent()),
        entity.getContentText(),
        entity.getReplyToMessageId(),
        deserializeMap(entity.getContextRefs()),
        entity.getCausationType(),
        entity.getCausationId(),
        entity.getChainDepth() == null ? 0 : entity.getChainDepth(),
        entity.getActivationId(),
        entity.getDraftId(),
        entity.getAttempt(),
        Boolean.TRUE.equals(entity.getInterrupted()),
        entity.getStatus(),
        entity.getRecalledAt(),
        entity.getRecalledBy(),
        mentions == null ? List.of() : mentions,
        entity.getCreateTime());
  }

  private MessageTaskLinkDto toTaskLinkDto(MessageTaskLinkEntity entity) {
    return new MessageTaskLinkDto(
        entity.getId(),
        entity.getMessageId(),
        entity.getConversationId(),
        entity.getTaskId(),
        entity.getLinkType(),
        deserializeStringList(entity.getFileIds()),
        entity.getCreateTime());
  }

  private String resolveClientMsgId(
      SendMessageCommand command, SenderType senderType, String resolvedText) {
    if (command.clientMsgId() != null && !command.clientMsgId().isBlank()) {
      return command.clientMsgId().trim();
    }
    if (senderType == SenderType.HUMAN) {
      throw new BizException(CommonErrorCode.COMMON_4000, "clientMsgId 不能为空");
    }
    if (command.activationId() != null && !command.activationId().isBlank()) {
      // R3: MCP post_message 未传 clientMsgId 时按 turn:{activationId}:{conversationId}:{内容哈希} 生成
      String hash = sha256Prefix(resolvedText == null ? "" : resolvedText);
      return "turn:" + command.activationId() + ":" + command.conversationId() + ":" + hash;
    }
    return null;
  }

  private static String extractContentText(String explicitText, Map<String, Object> content) {
    if (explicitText != null && !explicitText.isBlank()) {
      return explicitText;
    }
    if (content == null || content.isEmpty()) {
      return "";
    }
    for (String key : List.of("text", "markdown", "caption", "title", "summary")) {
      Object value = content.get(key);
      if (value instanceof String str && !str.isBlank()) {
        return str;
      }
    }
    return "";
  }

  private String serializeOrEmptyObject(Map<String, Object> value) {
    try {
      return objectMapper.writeValueAsString(value == null ? Map.of() : value);
    } catch (Exception e) {
      throw new IllegalStateException("Failed to serialize JSON object", e);
    }
  }

  private String serializeNullable(Object value) {
    if (value == null) {
      return null;
    }
    try {
      return objectMapper.writeValueAsString(value);
    } catch (Exception e) {
      throw new IllegalStateException("Failed to serialize nullable JSON value", e);
    }
  }

  public ParticipationMode participationMode(String messageId) {
    var message = messageMapper.selectById(messageId);
    // Older non-IM wake-ups can have a MESSAGE reference without a persisted IM body.
    if (message == null) return ParticipationMode.COLLABORATE;
    return ParticipationMode.parse(deserializeMap(message.getContent()).get("participationMode"));
  }

  public Optional<String> verificationReference(String conversationId, String messageId) {
    var message = messageMapper.selectById(messageId);
    if (message == null
        || !conversationId.equals(message.getConversationId())
        || !Boolean.TRUE.equals(message.getAgentReadable())
        || !"NORMAL".equals(message.getStatus())
        || !"HUMAN".equals(message.getSenderType())) return Optional.empty();
    var ref = deserializeMap(message.getContextRefs()).get("verificationId");
    return ref instanceof String id && !id.isBlank() && id.length() <= 64
        ? Optional.of(id)
        : Optional.empty();
  }

  private Map<String, Object> deserializeMap(String raw) {
    if (raw == null || raw.isBlank()) {
      return Map.of();
    }
    try {
      return objectMapper.readValue(raw, MAP_TYPE);
    } catch (Exception e) {
      throw new IllegalStateException("Failed to deserialize JSON object", e);
    }
  }

  private List<String> deserializeStringList(String raw) {
    if (raw == null || raw.isBlank()) {
      return List.of();
    }
    try {
      return objectMapper.readValue(raw, STRING_LIST_TYPE);
    } catch (Exception e) {
      throw new IllegalStateException("Failed to deserialize JSON list", e);
    }
  }

  private static String sha256Prefix(String input) {
    try {
      MessageDigest md = MessageDigest.getInstance("SHA-256");
      byte[] digest = md.digest(input.getBytes(StandardCharsets.UTF_8));
      return HexFormat.of().formatHex(digest).substring(0, 12);
    } catch (NoSuchAlgorithmException e) {
      throw new IllegalStateException("SHA-256 algorithm unavailable", e);
    }
  }

  private static long safeSeq(Long seq) {
    return seq == null ? 0L : seq;
  }

  private static LocalDateTime nowShanghai() {
    return LocalDateTime.now(SHANGHAI_ZONE);
  }

  private record ResolvedMention(
      MentionTargetType targetType, String targetMemberId, String targetUserId) {}

  private boolean validReply(SendMessageCommand command) {
    if (command.replyToMessageId() == null || command.replyToMessageId().isBlank()) return false;
    var original = messageMapper.selectById(command.replyToMessageId());
    return original != null
        && command.conversationId().equals(original.getConversationId())
        && "NORMAL".equals(original.getStatus())
        && Boolean.TRUE.equals(original.getAgentReadable())
        && !command.senderMemberId().equals(original.getSenderMemberId());
  }
}
