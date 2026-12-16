package com.cimi.teams.im.adapter;

import com.cimi.teams.bootstrap.ConditionalOnTeamsRole;
import com.cimi.teams.bootstrap.TeamsRole;
import com.cimi.teams.iam.api.IamFacade;
import com.cimi.teams.im.api.ActiveDraftDto;
import com.cimi.teams.im.api.MessagePageDto;
import com.cimi.teams.im.application.ImConversationService;
import com.cimi.teams.im.application.ImMessageService;
import com.cimi.teams.im.application.ImStreamService;
import com.cimi.teams.im.domain.ConversationStatus;
import com.cimi.teams.im.domain.ImDomainRules;
import com.cimi.teams.im.infrastructure.ConversationEntity;
import com.cimi.teams.im.infrastructure.WsSessionPushPort;
import com.cimi.teams.platform.core.error.BizException;
import com.cimi.teams.platform.core.error.TeamsErrorCode;
import java.io.IOException;
import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.handler.TextWebSocketHandler;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

/**
 * 原生 Spring WebSocket 帧协议处理器（{@code phase1-api.md §17}）。
 *
 * <p>仅在进程启用 {@link TeamsRole#GATEWAY} 角色时装配，完整支持：
 *
 * <ul>
 *   <li>连接建链时核销 {@code ?ticket=} 一次性票据，成功发 {@code AUTH_OK}，失败发 {@code AUTH_FAIL(WS_4011)} 并以关闭码
 *       {@code 4001} 断开。
 *   <li>{@code PING} → {@code PONG} 心跳响应。
 *   <li>{@code SUB}：{@code lastSeq} 可省略（R13）；归档会话允许订阅并返回 {@code readOnly:true}（R14）；{@code SUB_ACK}
 *       返回 {@code activeDrafts}（R5）；传入 {@code lastSeq} 落后时先推 {@code SYNC}（差距 > 500 返回 {@code
 *       truncated:true}，普通单批最多 100 条，R13）。
 *   <li>{@code UNSUB}、{@code READ}（触发 R9 游标更新并向本人其他端推 {@code UNREAD}）。
 *   <li>实现 {@link WsSessionPushPort} 支撑 {@code PUSH} / {@code CONV_UPDATED} / {@code UNREAD} /
 *       {@code STREAM_*} / {@code KICK} 实时推送。
 * </ul>
 */
@Component
@ConditionalOnTeamsRole(TeamsRole.GATEWAY)
public class ImWebSocketHandler extends TextWebSocketHandler implements WsSessionPushPort {
  @Override
  public Set<String> connectedUsers() {
    return Set.copyOf(sessionToUser.values());
  }

  private static final Logger log = LoggerFactory.getLogger(ImWebSocketHandler.class);
  private static final CloseStatus AUTH_FAIL_CLOSE_STATUS = new CloseStatus(4001, "AUTH_FAIL");
  private static final TypeReference<Map<String, Object>> MAP_TYPE = new TypeReference<>() {};

  private final IamFacade iamFacade;
  private final ImConversationService conversationService;
  private final ImMessageService messageService;
  private final ImStreamService streamService;
  private final ObjectMapper objectMapper;

  /** sessionId -> WebSocketSession */
  private final ConcurrentHashMap<String, WebSocketSession> sessionsById =
      new ConcurrentHashMap<>();

  /** sessionId -> userId */
  private final ConcurrentHashMap<String, String> sessionToUser = new ConcurrentHashMap<>();

  /** userId -> Set<sessionId> */
  private final ConcurrentHashMap<String, Set<String>> userSessions = new ConcurrentHashMap<>();

  /** conversationId -> Set<sessionId> */
  private final ConcurrentHashMap<String, Set<String>> conversationSubscribers =
      new ConcurrentHashMap<>();

  /** sessionId -> Set<conversationId> */
  private final ConcurrentHashMap<String, Set<String>> sessionSubscriptions =
      new ConcurrentHashMap<>();

  /**
   * Spring 自动装配构造器。
   *
   * @param iamFacade IAM 门面（核销一次性 WS 票据）
   * @param conversationService 会话应用服务
   * @param messageService 消息应用服务
   * @param streamService 流式草稿服务
   * @param objectMapperProvider 可选 Jackson 3 ObjectMapper
   */
  @Autowired
  public ImWebSocketHandler(
      IamFacade iamFacade,
      ImConversationService conversationService,
      ImMessageService messageService,
      ImStreamService streamService,
      ObjectProvider<ObjectMapper> objectMapperProvider) {
    this(
        iamFacade,
        conversationService,
        messageService,
        streamService,
        objectMapperProvider.getIfAvailable(() -> JsonMapper.builder().build()));
  }

  /**
   * 单元测试友好构造器。
   *
   * @param iamFacade IAM 门面
   * @param conversationService 会话应用服务
   * @param messageService 消息应用服务
   * @param streamService 流式草稿服务
   * @param objectMapper Jackson 3 ObjectMapper
   */
  public ImWebSocketHandler(
      IamFacade iamFacade,
      ImConversationService conversationService,
      ImMessageService messageService,
      ImStreamService streamService,
      ObjectMapper objectMapper) {
    this.iamFacade = Objects.requireNonNull(iamFacade, "iamFacade must not be null");
    this.conversationService =
        Objects.requireNonNull(conversationService, "conversationService must not be null");
    this.messageService = Objects.requireNonNull(messageService, "messageService must not be null");
    this.streamService = Objects.requireNonNull(streamService, "streamService must not be null");
    this.objectMapper = Objects.requireNonNull(objectMapper, "objectMapper must not be null");
  }

  @Override
  public void afterConnectionEstablished(WebSocketSession session) {
    String ticket = extractQueryParam(session.getUri(), "ticket");
    try {
      String userId = iamFacade.verifyAndConsumeWsTicket(ticket);
      registerSession(session, userId);
      sendFrame(
          session,
          "AUTH_OK",
          null,
          null,
          Map.of("userId", userId, "serverTime", Instant.now().toString()));
    } catch (BizException ex) {
      log.warn("WebSocket authentication failed for session {}: {}", session.getId(), ex.getCode());
      sendFrame(
          session,
          "AUTH_FAIL",
          null,
          null,
          Map.of("code", TeamsErrorCode.WS_4011.code(), "message", ex.getMessage()));
      closeQuietly(session, AUTH_FAIL_CLOSE_STATUS);
    }
  }

  @Override
  protected void handleTextMessage(WebSocketSession session, TextMessage message) {
    String userId = sessionToUser.get(session.getId());
    if (userId == null) {
      closeQuietly(session, AUTH_FAIL_CLOSE_STATUS);
      return;
    }

    Map<String, Object> frame;
    try {
      frame = objectMapper.readValue(message.getPayload(), MAP_TYPE);
    } catch (Exception ex) {
      log.warn("Malformed WebSocket frame from session {}: {}", session.getId(), ex.getMessage());
      return;
    }

    String type = asString(frame.get("t"));
    String frameId = asString(frame.get("id"));
    @SuppressWarnings("unchecked")
    Map<String, Object> data =
        frame.get("data") instanceof Map<?, ?> map ? (Map<String, Object>) map : Map.of();

    if (type == null) {
      return;
    }
    switch (type) {
      case "PING" ->
          sendFrame(session, "PONG", frameId, null, Map.of("serverTime", Instant.now().toString()));
      case "SUB" -> handleSubscribe(session, userId, frameId, data);
      case "UNSUB" -> handleUnsubscribe(session, asString(data.get("conversationId")));
      case "SEND" -> handleSend(session, userId, frameId, data);
      case "TYPING" -> {
        String c = asString(data.get("conversationId"));
        if (c != null && sessionSubscriptions.getOrDefault(session.getId(), Set.of()).contains(c)) {
          try {
            var member = conversationService.requireActiveMemberByUser(c, userId);
            broadcastToConversation(c, "TYPING", Map.of("memberId", member.getTeamMemberId()));
          } catch (BizException denied) {
            handleUnsubscribe(session, c);
          }
        }
      }
      case "DELIVERED" -> {
        String c = asString(data.get("conversationId"));
        Long seq = asLong(data.get("seq"));
        if (c != null
            && seq != null
            && sessionSubscriptions.getOrDefault(session.getId(), Set.of()).contains(c)) {
          try {
            conversationService.acknowledgeDelivery(c, userId, seq);
          } catch (BizException denied) {
            sendFrame(session, "DELIVERED_FAIL", frameId, c, Map.of("code", denied.getCode()));
          }
        }
      }
      case "READ" -> handleRead(session, userId, data);
      default -> log.debug("Ignored unsupported WebSocket frame type '{}' from {}", type, userId);
    }
  }

  @Override
  public void afterConnectionClosed(WebSocketSession session, CloseStatus status) {
    cleanupSession(session.getId());
  }

  @Override
  public void broadcastToConversation(
      String conversationId, String frameType, Map<String, Object> data) {
    Set<String> subscriberIds = conversationSubscribers.get(conversationId);
    if (subscriberIds == null || subscriberIds.isEmpty()) {
      return;
    }
    for (String sessionId : List.copyOf(subscriberIds)) {
      WebSocketSession session = sessionsById.get(sessionId);
      if (session != null && session.isOpen()) {
        sendFrame(session, frameType, null, conversationId, data);
      }
    }
  }

  @Override
  public void sendToUser(
      String userId,
      String excludeSessionId,
      String frameType,
      String conversationId,
      Map<String, Object> data) {
    Set<String> sessionIds = userSessions.get(userId);
    if (sessionIds == null || sessionIds.isEmpty()) {
      return;
    }
    for (String sessionId : List.copyOf(sessionIds)) {
      if (sessionId.equals(excludeSessionId)) {
        continue;
      }
      WebSocketSession session = sessionsById.get(sessionId);
      if (session != null && session.isOpen()) {
        sendFrame(session, frameType, null, conversationId, data);
      }
    }
  }

  @Override
  public void kickFromConversation(String userId, String conversationId, String reason) {
    Set<String> subscriberIds = conversationSubscribers.get(conversationId);
    if (subscriberIds == null || subscriberIds.isEmpty()) {
      return;
    }
    for (String sessionId : List.copyOf(subscriberIds)) {
      String owner = sessionToUser.get(sessionId);
      if (userId != null && !userId.equals(owner)) {
        continue;
      }
      subscriberIds.remove(sessionId);
      Set<String> subs = sessionSubscriptions.get(sessionId);
      if (subs != null) {
        subs.remove(conversationId);
      }
      WebSocketSession session = sessionsById.get(sessionId);
      if (session != null && session.isOpen()) {
        Map<String, Object> kickData = new LinkedHashMap<>();
        kickData.put("scope", "CONVERSATION");
        kickData.put("conversationId", conversationId);
        kickData.put("reason", reason);
        sendFrame(session, "KICK", null, conversationId, kickData);
      }
    }
  }

  @Override
  public void kickUserConnections(String userId, String reason) {
    Set<String> sessionIds = userSessions.get(userId);
    if (sessionIds == null || sessionIds.isEmpty()) {
      return;
    }
    for (String sessionId : List.copyOf(sessionIds)) {
      WebSocketSession session = sessionsById.get(sessionId);
      if (session != null && session.isOpen()) {
        Map<String, Object> kickData = new LinkedHashMap<>();
        kickData.put("scope", "CONNECTION");
        kickData.put("reason", reason);
        sendFrame(session, "KICK", null, null, kickData);
        closeQuietly(session, CloseStatus.POLICY_VIOLATION);
      }
      cleanupSession(sessionId);
    }
  }

  private void handleSubscribe(
      WebSocketSession session, String userId, String frameId, Map<String, Object> data) {
    String conversationId = asString(data.get("conversationId"));
    if (conversationId == null || conversationId.isBlank()) {
      sendFrame(
          session,
          "SUB_FAIL",
          frameId,
          null,
          Map.of("conversationId", "", "code", TeamsErrorCode.IM_4031.code()));
      return;
    }

    ConversationEntity conv;
    try {
      conv = conversationService.requireConversation(conversationId);
      conversationService.requireActiveMemberByUser(conversationId, userId);
    } catch (BizException ex) {
      sendFrame(
          session,
          "SUB_FAIL",
          frameId,
          conversationId,
          Map.of("conversationId", conversationId, "code", TeamsErrorCode.IM_4031.code()));
      return;
    }

    conversationSubscribers
        .computeIfAbsent(conversationId, k -> ConcurrentHashMap.newKeySet())
        .add(session.getId());
    sessionSubscriptions
        .computeIfAbsent(session.getId(), k -> ConcurrentHashMap.newKeySet())
        .add(conversationId);

    long serverLastSeq = conv.getLastSeq() == null ? 0L : conv.getLastSeq();
    Long clientLastSeq = asLong(data.get("lastSeq"));
    long delivered = conversationService.delivered(conversationId, userId);
    if (clientLastSeq == null && Boolean.TRUE.equals(data.get("resumeDelivered")))
      clientLastSeq = delivered;

    // R13: 传入 lastSeq 且落后服务端最新值时，先发 SYNC 再发 SUB_ACK
    if (clientLastSeq != null && clientLastSeq < serverLastSeq) {
      if (ImDomainRules.shouldTruncateSync(clientLastSeq, serverLastSeq)) {
        Map<String, Object> syncData = new LinkedHashMap<>();
        syncData.put("conversationId", conversationId);
        syncData.put("messages", List.of());
        syncData.put("nextSeq", clientLastSeq);
        syncData.put("hasMore", true);
        syncData.put("truncated", true);
        sendFrame(session, "SYNC", null, conversationId, syncData);
      } else {
        MessagePageDto page =
            messageService.readMessagesAfterSeq(
                conversationId, clientLastSeq, ImDomainRules.WS_SYNC_BATCH_LIMIT, false);
        Map<String, Object> syncData = new LinkedHashMap<>();
        syncData.put("conversationId", conversationId);
        syncData.put("messages", page.items());
        syncData.put("nextSeq", page.nextSeq());
        syncData.put("hasMore", page.hasMore());
        syncData.put("truncated", false);
        sendFrame(session, "SYNC", null, conversationId, syncData);
      }
    }

    // R5 & R14: 返回 activeDrafts 与 readOnly
    List<ActiveDraftDto> activeDrafts = streamService.listActiveDrafts(conversationId);
    boolean readOnly = ConversationStatus.ARCHIVED.name().equals(conv.getStatus());
    Map<String, Object> ackData = new LinkedHashMap<>();
    ackData.put("conversationId", conversationId);
    ackData.put("lastSeq", serverLastSeq);
    ackData.put("lastDeliveredSeq", delivered);
    ackData.put("activeDrafts", activeDrafts);
    ackData.put("readOnly", readOnly);
    sendFrame(session, "SUB_ACK", frameId, conversationId, ackData);
  }

  private void handleUnsubscribe(WebSocketSession session, String conversationId) {
    if (conversationId == null || conversationId.isBlank()) {
      return;
    }
    Set<String> subscribers = conversationSubscribers.get(conversationId);
    if (subscribers != null) {
      subscribers.remove(session.getId());
    }
    Set<String> subs = sessionSubscriptions.get(session.getId());
    if (subs != null) {
      subs.remove(conversationId);
    }
  }

  private void handleRead(WebSocketSession session, String userId, Map<String, Object> data) {
    String conversationId = asString(data.get("conversationId"));
    Long seq = asLong(data.get("seq"));
    if (conversationId == null || conversationId.isBlank() || seq == null) {
      return;
    }
    try {
      conversationService.markRead(conversationId, userId, seq, session.getId());
    } catch (BizException ex) {
      log.debug(
          "Ignored invalid READ frame from user {} on conv {}: {}",
          userId,
          conversationId,
          ex.getCode());
    }
  }

  private void registerSession(WebSocketSession session, String userId) {
    sessionsById.put(session.getId(), session);
    sessionToUser.put(session.getId(), userId);
    userSessions.computeIfAbsent(userId, k -> ConcurrentHashMap.newKeySet()).add(session.getId());
    sessionSubscriptions.putIfAbsent(session.getId(), ConcurrentHashMap.newKeySet());
  }

  private void cleanupSession(String sessionId) {
    sessionsById.remove(sessionId);
    String userId = sessionToUser.remove(sessionId);
    if (userId != null) {
      Set<String> ids = userSessions.get(userId);
      if (ids != null) {
        ids.remove(sessionId);
      }
    }
    Set<String> convIds = sessionSubscriptions.remove(sessionId);
    if (convIds != null) {
      for (String convId : convIds) {
        Set<String> subs = conversationSubscribers.get(convId);
        if (subs != null) {
          subs.remove(sessionId);
        }
      }
    }
  }

  private void sendFrame(
      WebSocketSession session, String type, String id, String conv, Map<String, Object> data) {
    Map<String, Object> envelope = new LinkedHashMap<>();
    envelope.put("t", type);
    if (id != null) {
      envelope.put("id", id);
    }
    if (conv != null) {
      envelope.put("conv", conv);
    }
    envelope.put("data", data == null ? Map.of() : data);
    try {
      String payload = objectMapper.writeValueAsString(envelope);
      synchronized (session) {
        if (session.isOpen()) {
          session.sendMessage(new TextMessage(payload));
        }
      }
    } catch (IOException ex) {
      log.warn("Failed to send WebSocket frame {} to session {}", type, session.getId(), ex);
    }
  }

  private static void closeQuietly(WebSocketSession session, CloseStatus status) {
    try {
      if (session.isOpen()) {
        session.close(status);
      }
    } catch (IOException ex) {
      log.debug("Failed to close WebSocket session {}: {}", session.getId(), ex.getMessage());
    }
  }

  private static String extractQueryParam(URI uri, String key) {
    if (uri == null || uri.getRawQuery() == null) {
      return null;
    }
    for (String pair : uri.getRawQuery().split("&")) {
      int idx = pair.indexOf('=');
      if (idx <= 0) {
        continue;
      }
      String name = URLDecoder.decode(pair.substring(0, idx), StandardCharsets.UTF_8);
      if (key.equals(name)) {
        return URLDecoder.decode(pair.substring(idx + 1), StandardCharsets.UTF_8);
      }
    }
    return null;
  }

  private static String asString(Object value) {
    return value == null ? null : String.valueOf(value);
  }

  private static Long asLong(Object value) {
    if (value == null) {
      return null;
    }
    if (value instanceof Number n) {
      return n.longValue();
    }
    try {
      return Long.parseLong(String.valueOf(value));
    } catch (NumberFormatException ex) {
      return null;
    }
  }

  private void handleSend(
      WebSocketSession session, String user, String frame, Map<String, Object> data) {
    String conversation = asString(data.get("conversationId"));
    try {
      Map<String, Object> fields = new LinkedHashMap<>(data);
      fields
          .keySet()
          .retainAll(
              Set.of(
                  "clientMsgId",
                  "type",
                  "interactionMode",
                  "content",
                  "mentions",
                  "replyToMessageId",
                  "contextRefs"));
      var request = objectMapper.convertValue(fields, MessageController.SendMessageRequest.class);
      if (conversation == null
          || conversation.isBlank()
          || request.clientMsgId() == null
          || request.clientMsgId().isBlank()
          || request.type() == null
          || request.type().isBlank()
          || request.content() == null
          || (request.mentions() != null
              && request.mentions().stream().anyMatch(java.util.Objects::isNull)))
        throw new IllegalArgumentException();
      var msg =
          messageService.sendHumanMessage(
              conversation,
              user,
              request.clientMsgId(),
              request.type(),
              request.interactionMode(),
              request.content(),
              request.mentions() == null ? List.of() : List.copyOf(request.mentions()),
              request.replyToMessageId(),
              request.contextRefs());
      sendFrame(
          session,
          "SEND_ACK",
          frame,
          conversation,
          Map.of("messageId", msg.id(), "seq", msg.seq(), "clientMsgId", request.clientMsgId()));
    } catch (BizException ex) {
      sendFrame(
          session, "SEND_FAIL", frame, conversation, Map.of("code", ex.getErrorCode().code()));
    } catch (IllegalArgumentException ex) {
      sendFrame(session, "SEND_FAIL", frame, conversation, Map.of("code", "COMMON_4000"));
    }
  }
}
