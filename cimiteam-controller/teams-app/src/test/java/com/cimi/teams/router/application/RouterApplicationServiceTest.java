package com.cimi.teams.router.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.cimi.teams.definition.api.CollabDefinitionDto;
import com.cimi.teams.definition.api.DefinitionFacade;
import com.cimi.teams.definition.api.GuardPolicyDto;
import com.cimi.teams.definition.api.RoutingPolicyDto;
import com.cimi.teams.guard.api.GuardCheckCommand;
import com.cimi.teams.guard.api.GuardCheckResultDto;
import com.cimi.teams.guard.api.GuardFacade;
import com.cimi.teams.im.api.MessageCreatedEvent;
import com.cimi.teams.im.api.MessageMentionDto;
import com.cimi.teams.org.api.OrgFacade;
import com.cimi.teams.org.api.TeamMemberDto;
import com.cimi.teams.router.api.RouteDecidedEvent;
import com.cimi.teams.router.api.RouteDecisionDto;
import com.cimi.teams.router.api.RouteMessageCommand;
import com.cimi.teams.router.domain.RouteAction;
import com.cimi.teams.router.domain.RoutePath;
import com.cimi.teams.router.domain.RouteRuleCode;
import com.cimi.teams.router.infrastructure.RouteDecisionEntity;
import com.cimi.teams.router.infrastructure.RouteDecisionMapper;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.context.ApplicationEventPublisher;
import tools.jackson.databind.json.JsonMapper;

/** {@link RouterApplicationService} 单元测试（确定性路由、Guard 准入联动、落库与事件发布）。 */
class RouterApplicationServiceTest {

  private DefinitionFacade definitionFacade;
  private OrgFacade orgFacade;
  private GuardFacade guardFacade;
  private RouteDecisionMapper routeDecisionMapper;
  private ApplicationEventPublisher eventPublisher;
  private RouterApplicationService service;

  @BeforeEach
  void setUp() {
    definitionFacade = mock(DefinitionFacade.class);
    orgFacade = mock(OrgFacade.class);
    guardFacade = mock(GuardFacade.class);
    routeDecisionMapper = mock(RouteDecisionMapper.class);
    eventPublisher = mock(ApplicationEventPublisher.class);

    var sessions = mock(com.cimi.teams.session.api.SessionFacade.class);
    var session = mock(com.cimi.teams.session.api.TeamSessionDto.class);
    when(session.id()).thenReturn("sess-1");
    when(session.collabDefinitionVersionId()).thenReturn("version-1");
    when(sessions.forMessage(any(), any(), any())).thenReturn(session);
    when(definitionFacade.versionForTeam("team-1", "version-1")).thenReturn(sampleDefinition());
    when(orgFacade.listActiveMembers("team-1"))
        .thenReturn(
            List.of(
                agentMember("agent-leader", true),
                agentMember("agent-dev", false),
                humanMember("human-1")));
    when(routeDecisionMapper.selectOne(any())).thenReturn(null);
    when(guardFacade.checkWakeupAdmission(any(GuardCheckCommand.class)))
        .thenReturn(new GuardCheckResultDto(true, null, null, null));

    service =
        new RouterApplicationService(
            sessions,
            mock(RoundtableTurns.class),
            definitionFacade,
            orgFacade,
            guardFacade,
            routeDecisionMapper,
            eventPublisher,
            JsonMapper.builder().build());
  }

  @Test
  void onMessageCreatedRoutesHumanMessageToLeaderAndPublishesEvent() {
    MessageCreatedEvent event =
        MessageCreatedEvent.of(
            "conv-1", "team-1", "msg-100", 10L, "human-1", "HUMAN", "TEXT", "NORMAL", true,
            List.of(), 0, null, "请帮我拆分需求");

    service.onMessageCreated(event);

    ArgumentCaptor<RouteDecisionEntity> entityCaptor =
        ArgumentCaptor.forClass(RouteDecisionEntity.class);
    verify(routeDecisionMapper).insert(entityCaptor.capture());
    assertThat(entityCaptor.getValue().getMessageId()).isEqualTo("msg-100");
    assertThat(entityCaptor.getValue().getPath()).isEqualTo(RoutePath.SLOW.name());
    assertThat(entityCaptor.getValue().getRuleCode())
        .isEqualTo(RouteRuleCode.LEADER_DEFAULT.name());
    assertThat(entityCaptor.getValue().getBlockedByGuard()).isFalse();

    ArgumentCaptor<RouteDecidedEvent> eventCaptor =
        ArgumentCaptor.forClass(RouteDecidedEvent.class);
    verify(eventPublisher).publishEvent(eventCaptor.capture());
    assertThat(eventCaptor.getValue().messageId()).isEqualTo("msg-100");
    assertThat(eventCaptor.getValue().targetMemberIds()).containsExactly("agent-leader");
    assertThat(eventCaptor.getValue().chainDepth()).isEqualTo(0);
    assertThat(eventCaptor.getValue().ruleCode()).isEqualTo(RouteRuleCode.LEADER_DEFAULT.name());
  }

  @Test
  void routeMessageBlocksWhenGuardRejectsWakeup() {
    when(guardFacade.checkWakeupAdmission(any(GuardCheckCommand.class)))
        .thenReturn(new GuardCheckResultDto(false, "CHAIN_DEPTH_EXCEEDED", "链式唤醒深度超限", "todo-99"));

    RouteMessageCommand cmd =
        new RouteMessageCommand(
            "conv-1",
            "team-1",
            "sess-1",
            "task-1",
            "msg-101",
            "agent-leader",
            "AGENT",
            "NORMAL",
            "ACTIVATION",
            true,
            List.of(
                new MessageMentionDto(
                    "mt-1", "msg-101", "conv-1", 11L, "MEMBER", "agent-dev", null)),
            7,
            1);

    RouteDecisionDto dto = service.routeMessage(cmd);

    assertThat(dto.action()).isEqualTo(RouteAction.NONE.name());
    assertThat(dto.path()).isEqualTo(RoutePath.NONE.name());
    assertThat(dto.ruleCode()).isEqualTo(RouteRuleCode.GUARD_BLOCKED.name());
    assertThat(dto.blockedByGuard()).isTrue();
    assertThat(dto.targetMemberIds()).isEmpty();

    ArgumentCaptor<RouteDecidedEvent> eventCaptor =
        ArgumentCaptor.forClass(RouteDecidedEvent.class);
    verify(eventPublisher).publishEvent(eventCaptor.capture());
    assertThat(eventCaptor.getValue().blockedByGuard()).isTrue();
    assertThat(eventCaptor.getValue().targetMemberIds()).isEmpty();
  }

  @Test
  void routeMessageSkipsGuardWhenEngineReturnsNone() {
    RouteMessageCommand cmd =
        new RouteMessageCommand(
            "conv-1", "team-1", "sess-1", null, "msg-102", "human-1", "HUMAN", "ASIDE", null, true,
            List.of(), 0, 0);

    RouteDecisionDto dto = service.routeMessage(cmd);

    assertThat(dto.action()).isEqualTo(RouteAction.NONE.name());
    assertThat(dto.ruleCode()).isEqualTo(RouteRuleCode.ASIDE_SKIP.name());
    assertThat(dto.blockedByGuard()).isFalse();
    verify(guardFacade, never()).checkWakeupAdmission(any());
  }

  @Test
  void routeMessageIsIdempotentByMessageId() {
    RouteDecisionEntity existing = new RouteDecisionEntity();
    existing.setId("rd-exist");
    existing.setMessageId("msg-dup");
    existing.setConversationId("conv-1");
    existing.setTeamSessionId("sess-1");
    existing.setPath("SLOW");
    existing.setTargets("[\"agent-leader\"]");
    existing.setRuleCode("LEADER_DEFAULT");
    existing.setRuleVersion("v1");
    existing.setReason("cached");
    existing.setBlockedByGuard(false);
    existing.setCreateTime(LocalDateTime.now());
    when(routeDecisionMapper.selectOne(any())).thenReturn(existing);

    RouteMessageCommand cmd =
        new RouteMessageCommand(
            "conv-1", "team-1", "sess-1", null, "msg-dup", "human-1", "HUMAN", "NORMAL", null, true,
            List.of(), 0, 0);

    RouteDecisionDto dto = service.routeMessage(cmd);

    assertThat(dto.id()).isEqualTo("rd-exist");
    assertThat(dto.targetMemberIds()).containsExactly("agent-leader");
    verify(routeDecisionMapper, never()).insert(any(RouteDecisionEntity.class));
    verify(eventPublisher, never()).publishEvent(any());
  }

  @Test
  void listRouteDecisionsReturnsMappedDtos() {
    RouteDecisionEntity entity = new RouteDecisionEntity();
    entity.setId("rd-1");
    entity.setMessageId("msg-1");
    entity.setConversationId("conv-1");
    entity.setTeamSessionId("sess-1");
    entity.setPath("SLOW");
    entity.setTargets("[\"agent-dev\"]");
    entity.setRuleCode("EXPLICIT_MENTION");
    entity.setRuleVersion("v1");
    entity.setReason("显式 @ 提及");
    entity.setBlockedByGuard(false);
    entity.setCreateTime(LocalDateTime.now());
    when(routeDecisionMapper.selectList(any())).thenReturn(List.of(entity));

    List<RouteDecisionDto> decisions = service.listRouteDecisions("conv-1", 20);

    assertThat(decisions).hasSize(1);
    assertThat(decisions.get(0).id()).isEqualTo("rd-1");
    assertThat(decisions.get(0).action()).isEqualTo(RouteAction.WAKE_AGENTS.name());
    assertThat(decisions.get(0).targetMemberIds()).containsExactly("agent-dev");
  }

  private static CollabDefinitionDto sampleDefinition() {
    return new CollabDefinitionDto(
        "def-1",
        "ver-1",
        1,
        "默认协作定义",
        "desc",
        true,
        "ACTIVE",
        "LEADER_CENTRALIZED",
        "instructions",
        new GuardPolicyDto(6, 4, 600, 4, 2000L),
        new RoutingPolicyDto(true, true, true));
  }

  private static TeamMemberDto agentMember(String id, boolean leader) {
    return new TeamMemberDto(
        id,
        "team-1",
        "AGENT",
        null,
        "agent-def-" + id,
        "Agent " + id,
        "MEMBER",
        leader,
        "resp",
        "ACTIVE",
        LocalDateTime.now(),
        null,
        1);
  }

  private static TeamMemberDto humanMember(String id) {
    return new TeamMemberDto(
        id,
        "team-1",
        "HUMAN",
        "user-1",
        null,
        "Alice",
        "OWNER",
        false,
        "owner",
        "ACTIVE",
        LocalDateTime.now(),
        null,
        1);
  }
}
