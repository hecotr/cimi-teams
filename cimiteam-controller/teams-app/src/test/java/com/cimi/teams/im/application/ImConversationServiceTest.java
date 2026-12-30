package com.cimi.teams.im.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.cimi.teams.im.api.ConversationDto;
import com.cimi.teams.im.api.CreateTeamChannelCommand;
import com.cimi.teams.im.domain.ConversationMemberStatus;
import com.cimi.teams.im.domain.ConversationStatus;
import com.cimi.teams.im.domain.HistoryVisibility;
import com.cimi.teams.im.infrastructure.ConversationEntity;
import com.cimi.teams.im.infrastructure.ConversationMapper;
import com.cimi.teams.im.infrastructure.ConversationMemberEntity;
import com.cimi.teams.im.infrastructure.ConversationMemberMapper;
import com.cimi.teams.im.infrastructure.MessageMentionMapper;
import com.cimi.teams.im.infrastructure.ReadCursorEntity;
import com.cimi.teams.im.infrastructure.ReadCursorMapper;
import com.cimi.teams.im.infrastructure.WsSessionPushPort;
import com.cimi.teams.org.api.OrgFacade;
import com.cimi.teams.org.api.TeamMemberDto;
import com.cimi.teams.org.api.TeamSummaryDto;
import com.cimi.teams.platform.core.error.BizException;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/** {@link ImConversationService} 单元测试（覆盖 R9 已读钳位、R14 重入重置与归档广播）。 */
class ImConversationServiceTest {

  private ConversationMapper conversationMapper;
  private ConversationMemberMapper memberMapper;
  private ReadCursorMapper readCursorMapper;
  private MessageMentionMapper mentionMapper;
  private OrgFacade orgFacade;
  private WsSessionPushPort wsPushPort;
  private ImConversationService service;

  @BeforeEach
  void setUp() {
    conversationMapper = mock(ConversationMapper.class);
    memberMapper = mock(ConversationMemberMapper.class);
    readCursorMapper = mock(ReadCursorMapper.class);
    mentionMapper = mock(MessageMentionMapper.class);
    orgFacade = mock(OrgFacade.class);
    wsPushPort = mock(WsSessionPushPort.class);
    service =
        new ImConversationService(
            conversationMapper,
            memberMapper,
            readCursorMapper,
            mentionMapper,
            orgFacade,
            wsPushPort);
  }

  @Test
  void newTaskAgentJoinsOnlyTheAssignedThreadAtItsCurrentSequence() {
    var conversation = activeConversation("thread", "team", 42, HistoryVisibility.ALL);
    conversation.setType("TASK_THREAD");
    when(conversationMapper.selectOne(any())).thenReturn(conversation);
    when(conversationMapper.selectById("thread")).thenReturn(conversation);
    var agent =
        new TeamMemberDto(
            "bot", "team", "AGENT", null, "profile", "worker", "MEMBER", false, null, "ACTIVE",
            null, null, 1);
    when(orgFacade.findMemberById("team", "bot")).thenReturn(Optional.of(agent));
    service.ensureTaskAgent("team", "thread", "bot");
    var added = ArgumentCaptor.forClass(ConversationMemberEntity.class);
    verify(memberMapper).insert(added.capture());
    assertThat(added.getValue().getJoinedSeq()).isEqualTo(42L);
    assertThat(added.getValue().getConversationId()).isEqualTo("thread");
    var cursor = ArgumentCaptor.forClass(ReadCursorEntity.class);
    verify(readCursorMapper).insert(cursor.capture());
    assertThat(cursor.getValue().getLastReadSeq()).isEqualTo(42L);
    when(memberMapper.selectOne(any())).thenReturn(added.getValue());
    assertThat(service.agentHistoryAfter("thread", "bot")).isEqualTo(42L);
    added.getValue().setStatus("REMOVED");
    assertThatThrownBy(() -> service.ensureTaskAgent("team", "thread", "bot"))
        .isInstanceOf(BizException.class);
    assertThatThrownBy(() -> service.agentHistoryAfter("thread", "bot"))
        .isInstanceOf(BizException.class);
  }

  @Test
  void createTeamChannelInitializesMembersAndCursors() {
    when(orgFacade.requireActiveTeam("t1"))
        .thenReturn(
            new TeamSummaryDto(
                "t1", "p1", "研发团队", null, null, "ACTIVE", "u1", "v1", "d1", null, false, null, 1,
                1L, null, null));
    TeamMemberDto owner =
        new TeamMemberDto(
            "m1", "t1", "HUMAN", "u1", null, "Alice", "OWNER", false, null, "ACTIVE", null, null,
            1);
    when(orgFacade.listActiveMembers("t1")).thenReturn(List.of(owner));

    ConversationDto dto =
        service.createTeamChannel(
            new CreateTeamChannelCommand("t1", null, "默认群组", "团队主群", true, null, List.of(), "u1"));

    assertThat(dto.teamId()).isEqualTo("t1");
    assertThat(dto.type()).isEqualTo("TEAM_CHANNEL");
    assertThat(dto.defaultChannel()).isTrue();
    assertThat(dto.responseMode()).isEqualTo("MENTION_ONLY");
    assertThat(dto.status()).isEqualTo("ACTIVE");
    verify(conversationMapper).insert(any(ConversationEntity.class));
    verify(memberMapper).insert(any(ConversationMemberEntity.class));
    verify(readCursorMapper).insert(any(ReadCursorEntity.class));
  }

  @Test
  void rejoinSinceJoinConversationReusesRecordAndResetsJoinedSeqAndCursorR14() {
    ConversationEntity conv = activeConversation("c1", "t1", 42L, HistoryVisibility.SINCE_JOIN);
    when(conversationMapper.selectById("c1")).thenReturn(conv);
    when(orgFacade.findHumanMember("t1", "u-admin"))
        .thenReturn(
            Optional.of(
                new TeamMemberDto(
                    "m-admin", "t1", "HUMAN", "u-admin", null, "Admin", "ADMIN", false, null,
                    "ACTIVE", null, null, 1)));
    when(orgFacade.findMemberById("t1", "m2"))
        .thenReturn(
            Optional.of(
                new TeamMemberDto(
                    "m2", "t1", "HUMAN", "u2", null, "Bob", "MEMBER", false, null, "ACTIVE", null,
                    null, 1)));

    ConversationMemberEntity removed = new ConversationMemberEntity();
    removed.setId("cm-existing");
    removed.setConversationId("c1");
    removed.setTeamMemberId("m2");
    removed.setMemberType("HUMAN");
    removed.setUserId("u2");
    removed.setStatus(ConversationMemberStatus.REMOVED.name());
    removed.setJoinedSeq(5L);
    when(memberMapper.selectOne(any())).thenReturn(removed);

    ReadCursorEntity existingCursor = new ReadCursorEntity();
    existingCursor.setId("rc-existing");
    existingCursor.setConversationId("c1");
    existingCursor.setTeamMemberId("m2");
    existingCursor.setLastReadSeq(10L);
    when(readCursorMapper.selectOne(any())).thenReturn(existingCursor);

    service.addMembers("c1", List.of("m2"), "u-admin");

    ArgumentCaptor<ConversationMemberEntity> memberCaptor =
        ArgumentCaptor.forClass(ConversationMemberEntity.class);
    verify(memberMapper).updateById(memberCaptor.capture());
    assertThat(memberCaptor.getValue().getId()).isEqualTo("cm-existing");
    assertThat(memberCaptor.getValue().getStatus())
        .isEqualTo(ConversationMemberStatus.ACTIVE.name());
    assertThat(memberCaptor.getValue().getJoinedSeq()).isEqualTo(42L);

    ArgumentCaptor<ReadCursorEntity> cursorCaptor = ArgumentCaptor.forClass(ReadCursorEntity.class);
    verify(readCursorMapper).updateById(cursorCaptor.capture());
    assertThat(cursorCaptor.getValue().getLastReadSeq()).isEqualTo(42L);
  }

  @Test
  void markReadClampsCursorAndPushesUnreadToOtherDevicesR9() {
    ConversationEntity conv = activeConversation("c1", "t1", 50L, HistoryVisibility.ALL);
    when(conversationMapper.selectById("c1")).thenReturn(conv);

    ConversationMemberEntity member = new ConversationMemberEntity();
    member.setId("cm1");
    member.setConversationId("c1");
    member.setTeamMemberId("m1");
    member.setUserId("u1");
    member.setStatus(ConversationMemberStatus.ACTIVE.name());
    member.setJoinedSeq(0L);
    when(memberMapper.selectOne(any())).thenReturn(member);

    ReadCursorEntity cursor = new ReadCursorEntity();
    cursor.setId("rc1");
    cursor.setConversationId("c1");
    cursor.setTeamMemberId("m1");
    cursor.setLastReadSeq(20L);
    when(readCursorMapper.selectOne(any())).thenReturn(cursor);
    when(mentionMapper.selectCount(any())).thenReturn(0L);

    // 上报 999 超过 lastSeq=50，应钳位为 50
    long updatedSeq = service.markRead("c1", "u1", 999L, "ws-session-1");
    assertThat(updatedSeq).isEqualTo(50L);

    ArgumentCaptor<ReadCursorEntity> cursorCaptor = ArgumentCaptor.forClass(ReadCursorEntity.class);
    verify(readCursorMapper).updateById(cursorCaptor.capture());
    assertThat(cursorCaptor.getValue().getLastReadSeq()).isEqualTo(50L);

    verify(wsPushPort)
        .sendToUser(eq("u1"), eq("ws-session-1"), eq("UNREAD"), eq("c1"), any(Map.class));
  }

  @Test
  void archiveAndUnarchiveBroadcastConvUpdatedAndKickR14() {
    ConversationEntity conv = activeConversation("c1", "t1", 10L, HistoryVisibility.ALL);
    when(conversationMapper.selectById("c1")).thenReturn(conv);
    when(orgFacade.findHumanMember("t1", "u-admin"))
        .thenReturn(
            Optional.of(
                new TeamMemberDto(
                    "m-admin", "t1", "HUMAN", "u-admin", null, "Admin", "ADMIN", false, null,
                    "ACTIVE", null, null, 1)));

    ConversationDto archived = service.archiveConversation("c1", "u-admin");
    assertThat(archived.status()).isEqualTo(ConversationStatus.ARCHIVED.name());
    verify(wsPushPort).kickFromConversation(isNull(), eq("c1"), eq("ARCHIVED"));
    verify(wsPushPort)
        .broadcastToConversation(
            eq("c1"),
            eq("CONV_UPDATED"),
            eq(Map.of("conversationId", "c1", "fields", List.of("status"))));

    conv.setStatus(ConversationStatus.ARCHIVED.name());
    ConversationDto unarchived = service.unarchiveConversation("c1", "u-admin");
    assertThat(unarchived.status()).isEqualTo(ConversationStatus.ACTIVE.name());
  }

  private static ConversationEntity activeConversation(
      String id, String teamId, long lastSeq, HistoryVisibility visibility) {
    ConversationEntity entity = new ConversationEntity();
    entity.setId(id);
    entity.setTeamId(teamId);
    entity.setTeamSessionId("ts1");
    entity.setType("TEAM_CHANNEL");
    entity.setName("测试群");
    entity.setIsDefault(false);
    entity.setStatus(ConversationStatus.ACTIVE.name());
    entity.setResponseMode("MENTION_ONLY");
    entity.setAgentsCanRead(true);
    entity.setHistoryVisibility(visibility.name());
    entity.setLastSeq(lastSeq);
    entity.setVersion(1);
    entity.setCreateTime(LocalDateTime.now());
    return entity;
  }
}
