package com.cimi.teams.im.adapter;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.cimi.teams.bootstrap.ConditionalOnTeamsRole;
import com.cimi.teams.bootstrap.TeamsRole;
import com.cimi.teams.iam.api.IamFacade;
import com.cimi.teams.im.api.ActiveDraftDto;
import com.cimi.teams.im.api.MessageDto;
import com.cimi.teams.im.api.MessagePageDto;
import com.cimi.teams.im.application.ImConversationService;
import com.cimi.teams.im.application.ImMessageService;
import com.cimi.teams.im.application.ImStreamService;
import com.cimi.teams.im.domain.ConversationStatus;
import com.cimi.teams.im.infrastructure.ConversationEntity;
import com.cimi.teams.im.infrastructure.ConversationMemberEntity;
import com.cimi.teams.platform.core.error.BizException;
import com.cimi.teams.platform.core.error.TeamsErrorCode;
import java.net.URI;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;
import tools.jackson.databind.json.JsonMapper;

/** {@link ImWebSocketHandler} 帧协议单元测试（覆盖 AUTH/PING/SUB/SYNC R13/readOnly R14/READ R9/KICK）。 */
class ImWebSocketHandlerTest {

  private IamFacade iamFacade;
  private ImConversationService conversationService;
  private ImMessageService messageService;
  private ImStreamService streamService;
  private ImWebSocketHandler handler;

  @BeforeEach
  void setUp() {
    iamFacade = mock(IamFacade.class);
    conversationService = mock(ImConversationService.class);
    messageService = mock(ImMessageService.class);
    streamService = mock(ImStreamService.class);
    handler =
        new ImWebSocketHandler(
            iamFacade,
            conversationService,
            messageService,
            streamService,
            JsonMapper.builder().build());
  }

  @Test
  void handlerIsGatedByGatewayTeamsRole() {
    ConditionalOnTeamsRole annotation =
        ImWebSocketHandler.class.getAnnotation(ConditionalOnTeamsRole.class);
    assertThat(annotation).isNotNull();
    assertThat(annotation.value()).isEqualTo(TeamsRole.GATEWAY);
  }

  @Test
  void invalidTicketSendsAuthFailAndClosesWith4001() throws Exception {
    when(iamFacade.verifyAndConsumeWsTicket("bad"))
        .thenThrow(new BizException(TeamsErrorCode.WS_4011));
    List<String> sent = new ArrayList<>();
    WebSocketSession session = mockSession("s1", "ws://localhost/ws?ticket=bad", sent);

    handler.afterConnectionEstablished(session);

    assertThat(sent).hasSize(1);
    assertThat(sent.get(0)).contains("\"t\":\"AUTH_FAIL\"").contains("WS_4011");
    verify(session).close(new CloseStatus(4001, "AUTH_FAIL"));
  }

  @Test
  void subArchivedConversationReturnsReadOnlyTrueAndActiveDraftsAndTruncatedSyncR5R13R14()
      throws Exception {
    when(iamFacade.verifyAndConsumeWsTicket("ok-ticket")).thenReturn("u1");
    List<String> sent = new ArrayList<>();
    WebSocketSession session = mockSession("s1", "ws://localhost/ws?ticket=ok-ticket", sent);
    handler.afterConnectionEstablished(session);
    assertThat(sent.get(0)).contains("\"t\":\"AUTH_OK\"").contains("\"userId\":\"u1\"");

    ConversationEntity archived = new ConversationEntity();
    archived.setId("c1");
    archived.setStatus(ConversationStatus.ARCHIVED.name());
    archived.setLastSeq(600L);
    when(conversationService.requireConversation("c1")).thenReturn(archived);
    when(conversationService.requireActiveMemberByUser("c1", "u1"))
        .thenReturn(new ConversationMemberEntity());
    when(streamService.listActiveDrafts("c1"))
        .thenReturn(List.of(new ActiveDraftDto("d1", "act1", "m-agent", 1, 5L)));

    // lastSeq=50, serverLastSeq=600 -> 差距 550 > 500 -> SYNC truncated=true
    handler.handleTextMessage(
        session,
        new TextMessage(
            "{\"t\":\"SUB\",\"id\":\"req-1\",\"data\":{\"conversationId\":\"c1\",\"lastSeq\":50}}"));

    assertThat(sent).hasSize(3);
    assertThat(sent.get(1))
        .contains("\"t\":\"SYNC\"")
        .contains("\"truncated\":true")
        .contains("\"hasMore\":true");
    assertThat(sent.get(2))
        .contains("\"t\":\"SUB_ACK\"")
        .contains("\"id\":\"req-1\"")
        .contains("\"readOnly\":true")
        .contains("\"draftId\":\"d1\"");
  }

  @Test
  void pingReturnsPongAndReadDelegatesToMarkReadAndKickClosesConnection() throws Exception {
    when(iamFacade.verifyAndConsumeWsTicket("t1")).thenReturn("u1");
    List<String> sent = new ArrayList<>();
    WebSocketSession session = mockSession("s1", "ws://localhost/ws?ticket=t1", sent);
    handler.afterConnectionEstablished(session);

    handler.handleTextMessage(
        session, new TextMessage("{\"t\":\"PING\",\"id\":\"p1\",\"data\":{}}"));
    assertThat(sent.get(1)).contains("\"t\":\"PONG\"");

    handler.handleTextMessage(
        session,
        new TextMessage(
            "{\"t\":\"READ\",\"id\":\"r1\",\"data\":{\"conversationId\":\"c1\",\"seq\":88}}"));
    verify(conversationService).markRead("c1", "u1", 88L, "s1");

    handler.kickUserConnections("u1", "REVOKED");
    assertThat(sent.get(2))
        .contains("\"t\":\"KICK\"")
        .contains("\"scope\":\"CONNECTION\"")
        .contains("\"reason\":\"REVOKED\"");
    verify(session).close(any(CloseStatus.class));
  }

  @Test
  void subWithoutLastSeqSkipsSyncAndReturnsSubAckR13() throws Exception {
    when(iamFacade.verifyAndConsumeWsTicket("t2")).thenReturn("u1");
    List<String> sent = new ArrayList<>();
    WebSocketSession session = mockSession("s2", "ws://localhost/ws?ticket=t2", sent);
    handler.afterConnectionEstablished(session);

    ConversationEntity active = new ConversationEntity();
    active.setId("c1");
    active.setStatus(ConversationStatus.ACTIVE.name());
    active.setLastSeq(15L);
    when(conversationService.requireConversation("c1")).thenReturn(active);
    when(conversationService.requireActiveMemberByUser("c1", "u1"))
        .thenReturn(new ConversationMemberEntity());
    when(streamService.listActiveDrafts("c1")).thenReturn(List.of());

    handler.handleTextMessage(
        session,
        new TextMessage("{\"t\":\"SUB\",\"id\":\"req-2\",\"data\":{\"conversationId\":\"c1\"}}"));

    assertThat(sent).hasSize(2);
    assertThat(sent.get(1)).contains("\"t\":\"SUB_ACK\"").contains("\"readOnly\":false");
  }

  @Test
  void subWithSmallGapSendsSyncBatchBeforeSubAckR13() throws Exception {
    when(iamFacade.verifyAndConsumeWsTicket("t3")).thenReturn("u1");
    List<String> sent = new ArrayList<>();
    WebSocketSession session = mockSession("s3", "ws://localhost/ws?ticket=t3", sent);
    handler.afterConnectionEstablished(session);

    ConversationEntity active = new ConversationEntity();
    active.setId("c1");
    active.setStatus(ConversationStatus.ACTIVE.name());
    active.setLastSeq(12L);
    when(conversationService.requireConversation("c1")).thenReturn(active);
    when(conversationService.requireActiveMemberByUser("c1", "u1"))
        .thenReturn(new ConversationMemberEntity());
    when(streamService.listActiveDrafts("c1")).thenReturn(List.of());
    MessageDto msg =
        new MessageDto(
            "m11",
            "c1",
            11L,
            "m1",
            "HUMAN",
            "TEXT",
            "NORMAL",
            "CONVERSATION",
            true,
            Map.of("text", "hi"),
            "hi",
            null,
            Map.of(),
            "USER",
            null,
            0,
            null,
            null,
            null,
            false,
            "NORMAL",
            null,
            null,
            List.of(),
            null);
    when(messageService.readMessagesAfterSeq(eq("c1"), eq(10L), eq(100), eq(false)))
        .thenReturn(new MessagePageDto(List.of(msg), 11L, false, 12L));

    handler.handleTextMessage(
        session,
        new TextMessage(
            "{\"t\":\"SUB\",\"id\":\"req-3\",\"data\":{\"conversationId\":\"c1\",\"lastSeq\":10}}"));

    assertThat(sent).hasSize(3);
    assertThat(sent.get(1))
        .contains("\"t\":\"SYNC\"")
        .contains("\"truncated\":false")
        .contains("\"m11\"");
    assertThat(sent.get(2)).contains("\"t\":\"SUB_ACK\"");
    handler.handleTextMessage(
        session,
        new TextMessage("{\"t\":\"DELIVERED\",\"data\":{\"conversationId\":\"c1\",\"seq\":11}}"));
    verify(conversationService).acknowledgeDelivery("c1", "u1", 11L);
    when(conversationService.delivered("c1", "u1")).thenReturn(10L);
    handler.handleTextMessage(
        session,
        new TextMessage(
            "{\"t\":\"SUB\",\"data\":{\"conversationId\":\"c1\",\"resumeDelivered\":true}}"));
    assertThat(sent.get(3)).contains("SYNC", "m11");
    assertThat(sent.get(4)).contains("lastDeliveredSeq", "10");
  }

  private static WebSocketSession mockSession(String id, String uri, List<String> sentOut)
      throws Exception {
    WebSocketSession session = mock(WebSocketSession.class);
    when(session.getId()).thenReturn(id);
    when(session.getUri()).thenReturn(URI.create(uri));
    when(session.isOpen()).thenReturn(true);
    org.mockito.Mockito.doAnswer(
            inv -> {
              TextMessage msg = inv.getArgument(0);
              sentOut.add(msg.getPayload());
              return null;
            })
        .when(session)
        .sendMessage(any(TextMessage.class));
    return session;
  }

  @Test
  void sendUsesTicketIdentityAndReturnsSequence() throws Exception {
    when(iamFacade.verifyAndConsumeWsTicket("ticket")).thenReturn("alice");
    List<String> sent = new ArrayList<>();
    var session = mockSession("s", "ws://localhost/ws?ticket=ticket", sent);
    handler.afterConnectionEstablished(session);
    var message = mock(MessageDto.class);
    when(message.id()).thenReturn("m1");
    when(message.seq()).thenReturn(12L);
    when(messageService.sendHumanMessage(
            "c",
            "alice",
            "client",
            "TEXT",
            null,
            java.util.Map.of("text", "hi"),
            List.of(),
            null,
            null))
        .thenReturn(message);
    handler.handleTextMessage(
        session,
        new TextMessage(
"""
{"t":"SEND","id":"req","data":{"conversationId":"c","senderMemberId":"spoof","clientMsgId":"client","type":"TEXT","content":{"text":"hi"}}}
"""));
    assertThat(sent.get(1)).contains("SEND_ACK", "m1", "client", "12", "req");
  }
}
