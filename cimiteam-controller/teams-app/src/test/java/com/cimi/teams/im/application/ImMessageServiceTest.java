package com.cimi.teams.im.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.cimi.teams.im.api.MentionInput;
import com.cimi.teams.im.api.MessageCreatedEvent;
import com.cimi.teams.im.api.MessageDto;
import com.cimi.teams.im.api.MessagePageDto;
import com.cimi.teams.im.api.MessageRecalledEvent;
import com.cimi.teams.im.api.SendMessageCommand;
import com.cimi.teams.im.domain.ConversationMemberStatus;
import com.cimi.teams.im.domain.ConversationStatus;
import com.cimi.teams.im.domain.HistoryVisibility;
import com.cimi.teams.im.domain.InteractionMode;
import com.cimi.teams.im.domain.MessageStatus;
import com.cimi.teams.im.domain.MessageType;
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
import com.cimi.teams.im.infrastructure.MessageTaskLinkMapper;
import com.cimi.teams.im.infrastructure.ReadCursorEntity;
import com.cimi.teams.im.infrastructure.ReadCursorMapper;
import com.cimi.teams.im.infrastructure.WsSessionPushPort;
import com.cimi.teams.org.api.OrgFacade;
import com.cimi.teams.platform.core.error.BizException;
import com.cimi.teams.platform.core.error.CommonErrorCode;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.context.ApplicationEventPublisher;
import tools.jackson.databind.json.JsonMapper;

/** {@link ImMessageService} 单元测试（覆盖 R2/R3/R4/R8/R9/R10）。 */
class ImMessageServiceTest {

  private ConversationMapper conversationMapper;
  private ConversationMemberMapper memberMapper;
  private MessageMapper messageMapper;
  private MessageSendDedupMapper dedupMapper;
  private MessageMentionMapper mentionMapper;
  private ReadCursorMapper readCursorMapper;
  private MessageTaskLinkMapper taskLinkMapper;
  private OrgFacade orgFacade;
  private ApplicationEventPublisher eventPublisher;
  private WsSessionPushPort wsPushPort;
  private ImMessageService service;

  @BeforeEach
  void setUp() {
    // The unit fixture has no Spring mapper scanner to register the projection's column names.
    TableInfoHelper.initTableInfo(
        new MapperBuilderAssistant(new MybatisConfiguration(), "im-message-test"),
        MessageSendDedupEntity.class);
    conversationMapper = mock(ConversationMapper.class);
    memberMapper = mock(ConversationMemberMapper.class);
    messageMapper = mock(MessageMapper.class);
    dedupMapper = mock(MessageSendDedupMapper.class);
    mentionMapper = mock(MessageMentionMapper.class);
    readCursorMapper = mock(ReadCursorMapper.class);
    taskLinkMapper = mock(MessageTaskLinkMapper.class);
    orgFacade = mock(OrgFacade.class);
    eventPublisher = mock(ApplicationEventPublisher.class);
    wsPushPort = mock(WsSessionPushPort.class);

    service =
        new ImMessageService(
            conversationMapper,
            memberMapper,
            messageMapper,
            dedupMapper,
            mentionMapper,
            readCursorMapper,
            taskLinkMapper,
            orgFacade,
            eventPublisher,
            wsPushPort,
            JsonMapper.builder().build());
  }

  @Test
  void sendMessageSnapshotsAgentReadableRecordsMentionSeqAdvancesCursorAndPublishesEvent() {
    ConversationEntity conv = activeConv("c1", "t1", false, 9L);
    when(conversationMapper.selectById("c1")).thenReturn(conv);
    when(conversationMapper.incrementAndGetLastSeq("c1")).thenReturn(10L);

    ConversationMemberEntity sender = activeMember("c1", "m1", "HUMAN", "u1");
    ConversationMemberEntity target = activeMember("c1", "m2", "AGENT", null);
    when(memberMapper.selectOne(any())).thenReturn(sender, target);
    when(dedupMapper.selectOne(any())).thenReturn(null);

    ReadCursorEntity senderCursor = new ReadCursorEntity();
    senderCursor.setId("rc1");
    senderCursor.setConversationId("c1");
    senderCursor.setTeamMemberId("m1");
    senderCursor.setLastReadSeq(5L);
    when(readCursorMapper.selectOne(any())).thenReturn(senderCursor);

    SendMessageCommand cmd =
        new SendMessageCommand(
            "c1",
            "cli-001",
            "m1",
            "HUMAN",
            "MARKDOWN",
            "NORMAL",
            Map.of("markdown", "@devA 请改成分页"),
            null,
            List.of(new MentionInput("MEMBER", "m2")),
            null,
            null,
            "USER",
            null,
            0,
            null,
            null,
            null,
            false);

    MessageDto result = service.sendMessage(cmd);

    assertThat(result.seq()).isEqualTo(10L);
    // R10: 会话 agentsCanRead=false，快照写入 agentReadable=false
    assertThat(result.agentReadable()).isFalse();

    // R8: mention 记录包含 seq=10
    ArgumentCaptor<MessageMentionEntity> mentionCaptor =
        ArgumentCaptor.forClass(MessageMentionEntity.class);
    verify(mentionMapper).insert(mentionCaptor.capture());
    assertThat(mentionCaptor.getValue().getSeq()).isEqualTo(10L);
    assertThat(mentionCaptor.getValue().getTargetMemberId()).isEqualTo("m2");

    // R9: 发送者游标推进至 GREATEST(5, 10) = 10
    ArgumentCaptor<ReadCursorEntity> cursorCaptor = ArgumentCaptor.forClass(ReadCursorEntity.class);
    verify(readCursorMapper).updateById(cursorCaptor.capture());
    assertThat(cursorCaptor.getValue().getLastReadSeq()).isEqualTo(10L);

    verify(eventPublisher).publishEvent(any(MessageCreatedEvent.class));
    verify(wsPushPort).broadcastToConversation(eq("c1"), eq("PUSH"), any(Map.class));
  }

  @Test
  void sendMessageWithSameClientMsgIdInDifferentConversationThrowsCommon4092R3() {
    ConversationEntity conv = activeConv("c2", "t1", true, 3L);
    when(conversationMapper.selectById("c2")).thenReturn(conv);
    when(memberMapper.selectOne(any())).thenReturn(activeMember("c2", "m1", "HUMAN", "u1"));

    MessageSendDedupEntity existing = new MessageSendDedupEntity();
    existing.setSenderMemberId("m1");
    existing.setClientMsgId("dup-key");
    existing.setConversationId("c1");
    existing.setMessageId("msg-old");
    existing.setSeq(7L);
    when(dedupMapper.selectOne(any())).thenReturn(existing);

    SendMessageCommand cmd =
        new SendMessageCommand(
            "c2",
            "dup-key",
            "m1",
            "HUMAN",
            "TEXT",
            "NORMAL",
            Map.of("text", "hi"),
            "hi",
            List.of(),
            null,
            null,
            "USER",
            null,
            0,
            null,
            null,
            null,
            false);

    assertThatThrownBy(() -> service.sendMessage(cmd))
        .isInstanceOf(BizException.class)
        .extracting(e -> ((BizException) e).getErrorCode())
        .isEqualTo(CommonErrorCode.COMMON_4092);
    verify(messageMapper, never()).insert(any(MessageEntity.class));
  }

  @Test
  void recallMessageMarksRecalledAndAppendsAsideTombstoneWithNewSeqR4() {
    MessageEntity original = new MessageEntity();
    original.setId("msg-1");
    original.setConversationId("c1");
    original.setSeq(15L);
    original.setSenderMemberId("m1");
    original.setSenderType("HUMAN");
    original.setType(MessageType.TEXT.name());
    original.setInteractionMode(InteractionMode.NORMAL.name());
    original.setAgentReadable(true);
    original.setContent("{\"text\":\"typo\"}");
    original.setContentText("typo");
    original.setStatus(MessageStatus.NORMAL.name());
    original.setCreateTime(LocalDateTime.now().minusSeconds(10));

    ConversationEntity conv = activeConv("c1", "t1", true, 15L);
    conv.setLastMessageId("msg-1");

    when(messageMapper.selectById("msg-1")).thenReturn(original);
    when(conversationMapper.selectById("c1")).thenReturn(conv);
    when(memberMapper.selectOne(any())).thenReturn(activeMember("c1", "m1", "HUMAN", "u1"));
    when(conversationMapper.incrementAndGetLastSeq("c1")).thenReturn(16L);
    when(mentionMapper.selectList(any())).thenReturn(List.of());

    MessageDto recalled = service.recallMessage("msg-1", "u1", false);
    assertThat(recalled.status()).isEqualTo(MessageStatus.RECALLED.name());

    ArgumentCaptor<MessageEntity> insertCaptor = ArgumentCaptor.forClass(MessageEntity.class);
    verify(messageMapper, times(1)).insert(insertCaptor.capture());
    MessageEntity tombstone = insertCaptor.getValue();
    assertThat(tombstone.getSeq()).isEqualTo(16L);
    assertThat(tombstone.getType()).isEqualTo(MessageType.SYSTEM.name());
    assertThat(tombstone.getInteractionMode()).isEqualTo(InteractionMode.ASIDE.name());
    assertThat(tombstone.getContent()).contains("MESSAGE_RECALLED").contains("msg-1");

    verify(eventPublisher).publishEvent(any(MessageRecalledEvent.class));
    verify(wsPushPort).broadcastToConversation(eq("c1"), eq("PUSH"), any(Map.class));
  }

  @Test
  void readMessagesAfterSeqAdvancesNextSeqAcrossAgentFilteredMessagesR2AndR10() {
    ConversationEntity conv = activeConv("c1", "t1", true, 12L);
    when(conversationMapper.selectById("c1")).thenReturn(conv);

    MessageEntity m10 = simpleMsg("m10", "c1", 10L, true);
    MessageEntity m11 = simpleMsg("m11", "c1", 11L, false);
    MessageEntity m12 = simpleMsg("m12", "c1", 12L, true);
    when(messageMapper.selectList(any())).thenReturn(List.of(m10, m11, m12));
    when(mentionMapper.selectList(any())).thenReturn(List.of());

    MessagePageDto page = service.readMessagesAfterSeq("c1", 9L, 50, true);
    assertThat(page.items()).extracting(MessageDto::seq).containsExactly(10L, 12L);
    assertThat(page.nextSeq()).isEqualTo(12L);
    assertThat(page.hasMore()).isFalse();
    assertThat(page.lastSeq()).isEqualTo(12L);
  }

  @Test
  void pageExposesClientIdsOnlyForOwnVisibleHumanMessages() {
    when(conversationMapper.selectById("c1")).thenReturn(activeConv("c1", "t1", true, 10L));
    when(memberMapper.selectOne(any())).thenReturn(activeMember("c1", "m1", "HUMAN", "u1"));
    when(messageMapper.selectList(any())).thenReturn(List.of(simpleMsg("r1", "c1", 10L, true)));
    var receipt = new MessageSendDedupEntity();
    receipt.setMessageId("r1");
    receipt.setClientMsgId("optimistic-1");
    when(dedupMapper.selectList(any())).thenReturn(List.of(receipt));
    assertThat(service.listMessages("c1", "u1", 0L, null, 50).clientMessageIds())
        .containsExactlyEntriesOf(Map.of("r1", "optimistic-1"));
    when(memberMapper.selectOne(any())).thenReturn(activeMember("c1", "m2", "HUMAN", "u2"));
    assertThat(service.listMessages("c1", "u2", 0L, null, 50).clientMessageIds()).isEmpty();
    assertThat(service.readMessagesAfterSeq("c1", 0L, 50, true).clientMessageIds()).isEmpty();
  }

  @Test
  void listMessagesBeforeSeqReturnsNullNextSeqPerR2() {
    ConversationEntity conv = activeConv("c1", "t1", true, 20L);
    when(conversationMapper.selectById("c1")).thenReturn(conv);
    when(memberMapper.selectOne(any())).thenReturn(activeMember("c1", "m1", "HUMAN", "u1"));
    when(messageMapper.selectList(any()))
        .thenReturn(List.of(simpleMsg("m19", "c1", 19L, true), simpleMsg("m18", "c1", 18L, true)));
    when(mentionMapper.selectList(any())).thenReturn(List.of());

    MessagePageDto page = service.listMessages("c1", "u1", null, 20L, 50);
    assertThat(page.nextSeq()).isNull();
    assertThat(page.items()).extracting(MessageDto::seq).containsExactly(19L, 18L);
  }

  private static ConversationEntity activeConv(
      String id, String teamId, boolean agentsCanRead, long lastSeq) {
    ConversationEntity conv = new ConversationEntity();
    conv.setId(id);
    conv.setTeamId(teamId);
    conv.setTeamSessionId("ts1");
    conv.setType("TEAM_CHANNEL");
    conv.setName("默认群");
    conv.setStatus(ConversationStatus.ACTIVE.name());
    conv.setResponseMode("MENTION_ONLY");
    conv.setAgentsCanRead(agentsCanRead);
    conv.setHistoryVisibility(HistoryVisibility.ALL.name());
    conv.setLastSeq(lastSeq);
    conv.setVersion(1);
    return conv;
  }

  private static ConversationMemberEntity activeMember(
      String convId, String memberId, String type, String userId) {
    ConversationMemberEntity m = new ConversationMemberEntity();
    m.setId("cm-" + memberId);
    m.setConversationId(convId);
    m.setTeamMemberId(memberId);
    m.setMemberType(type);
    m.setUserId(userId);
    m.setStatus(ConversationMemberStatus.ACTIVE.name());
    m.setJoinedSeq(0L);
    return m;
  }

  private static MessageEntity simpleMsg(
      String id, String convId, long seq, boolean agentReadable) {
    MessageEntity m = new MessageEntity();
    m.setId(id);
    m.setConversationId(convId);
    m.setSeq(seq);
    m.setSenderMemberId("m1");
    m.setSenderType("HUMAN");
    m.setType("TEXT");
    m.setInteractionMode("NORMAL");
    m.setVisibilityScope("CONVERSATION");
    m.setAgentReadable(agentReadable);
    m.setContent("{\"text\":\"msg" + seq + "\"}");
    m.setContentText("msg" + seq);
    m.setChainDepth(0);
    m.setInterrupted(false);
    m.setStatus("NORMAL");
    m.setCreateTime(LocalDateTime.now());
    return m;
  }
}
