package com.cimi.teams.session.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.cimi.teams.agent.api.AgentFacade;
import com.cimi.teams.agent.api.AgentProfileDto;
import com.cimi.teams.definition.api.CollabDefinitionDto;
import com.cimi.teams.definition.api.DefinitionFacade;
import com.cimi.teams.definition.api.GuardPolicyDto;
import com.cimi.teams.definition.api.RoutingPolicyDto;
import com.cimi.teams.org.api.OrgFacade;
import com.cimi.teams.org.api.TeamMemberDto;
import com.cimi.teams.org.api.TeamMemberRemovedEvent;
import com.cimi.teams.org.api.TeamSummaryDto;
import com.cimi.teams.platform.core.error.BizException;
import com.cimi.teams.platform.core.error.CommonErrorCode;
import com.cimi.teams.platform.core.error.TeamsErrorCode;
import com.cimi.teams.session.api.IssuedMcpCredentialDto;
import com.cimi.teams.session.api.McpCredentialPrincipalDto;
import com.cimi.teams.session.api.MemberSessionDto;
import com.cimi.teams.session.api.TeamSessionDto;
import com.cimi.teams.session.domain.McpCredentialToken;
import com.cimi.teams.session.domain.MemberSessionStatus;
import com.cimi.teams.session.domain.TeamSessionKind;
import com.cimi.teams.session.domain.TeamSessionStatus;
import com.cimi.teams.session.infrastructure.MemberSessionEntity;
import com.cimi.teams.session.infrastructure.MemberSessionMapper;
import com.cimi.teams.session.infrastructure.TeamSessionEntity;
import com.cimi.teams.session.infrastructure.TeamSessionMapper;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/** {@link SessionApplicationService} 核心用例与 R19 / R24 规则单元测试。 */
class SessionApplicationServiceTest {

  private static final ZoneId SHANGHAI = ZoneId.of("Asia/Shanghai");
  private static final Instant FIXED_INSTANT = Instant.parse("2026-12-12T06:00:00Z");

  private TeamSessionMapper teamSessionMapper;
  private MemberSessionMapper memberSessionMapper;
  private OrgFacade orgFacade;
  private DefinitionFacade definitionFacade;
  private AgentFacade agentFacade;
  private Clock fixedClock;
  private SessionApplicationService service;

  @BeforeEach
  void setUp() {
    teamSessionMapper = mock(TeamSessionMapper.class);
    memberSessionMapper = mock(MemberSessionMapper.class);
    orgFacade = mock(OrgFacade.class);
    definitionFacade = mock(DefinitionFacade.class);
    agentFacade = mock(AgentFacade.class);
    fixedClock = Clock.fixed(FIXED_INSTANT, SHANGHAI);
    service =
        new SessionApplicationService(
            mock(com.cimi.teams.task.api.TaskWorkflow.class),
            teamSessionMapper,
            memberSessionMapper,
            orgFacade,
            definitionFacade,
            agentFacade,
            fixedClock);
  }

  @Test
  void ensureTeamSessionCreatesNewWhenAbsentAndReusesWhenPresent() {
    when(teamSessionMapper.selectOne(any())).thenReturn(null);
    when(orgFacade.requireActiveTeam("team-1")).thenReturn(sampleTeam("team-1"));
    when(definitionFacade.getEffectiveDefinitionForTeam("team-1"))
        .thenReturn(sampleCollabDefinition());
    when(teamSessionMapper.insert(any(TeamSessionEntity.class)))
        .thenAnswer(
            inv -> {
              TeamSessionEntity entity = inv.getArgument(0);
              entity.setId("ts-1");
              return 1;
            });

    TeamSessionDto created =
        service.ensureTeamSession("team-1", TeamSessionKind.DISCUSSION.name(), "conv-1", null);

    assertThat(created.id()).isEqualTo("ts-1");
    assertThat(created.teamId()).isEqualTo("team-1");
    assertThat(created.kind()).isEqualTo("DISCUSSION");
    assertThat(created.teamVersionId()).isEqualTo("tv-1");
    assertThat(created.collabDefinitionVersionId()).isEqualTo("def-ver-1");
    assertThat(created.conversationId()).isEqualTo("conv-1");
    assertThat(created.status()).isEqualTo(TeamSessionStatus.ACTIVE.name());
    assertThat(created.agentTurnCount()).isZero();

    // 已存在时直接复用，不重复插入
    TeamSessionEntity existing = sampleTeamSessionEntity("ts-1", "team-1", "ACTIVE");
    when(teamSessionMapper.selectOne(any())).thenReturn(existing);
    TeamSessionDto reused =
        service.ensureTeamSession("team-1", TeamSessionKind.DISCUSSION.name(), "conv-1", null);
    assertThat(reused.id()).isEqualTo("ts-1");
  }

  @Test
  void ensureMemberSessionCreatesForActiveAgentAndRejectsHumanMember() {
    TeamSessionEntity teamSession = sampleTeamSessionEntity("ts-1", "team-1", "ACTIVE");
    when(memberSessionMapper.selectOne(any())).thenReturn(null);
    when(teamSessionMapper.selectById("ts-1")).thenReturn(teamSession);
    when(orgFacade.findMemberById("team-1", "m-agent-1"))
        .thenReturn(Optional.of(sampleAgentMember("m-agent-1", "team-1", "agent-def-1")));
    when(agentFacade.findActiveProfile("agent-def-1"))
        .thenReturn(Optional.of(sampleAgentProfile("agent-def-1")));
    when(memberSessionMapper.insert(any(MemberSessionEntity.class)))
        .thenAnswer(
            inv -> {
              MemberSessionEntity entity = inv.getArgument(0);
              entity.setId("ms-1");
              return 1;
            });

    MemberSessionDto dto = service.ensureMemberSession("ts-1", "m-agent-1");

    assertThat(dto.id()).isEqualTo("ms-1");
    assertThat(dto.teamSessionId()).isEqualTo("ts-1");
    assertThat(dto.teamMemberId()).isEqualTo("m-agent-1");
    assertThat(dto.providerCode()).isEqualTo("OPENCODE_ACP");
    assertThat(dto.status()).isEqualTo(MemberSessionStatus.ACTIVE.name());
    assertThat(dto.consumedSeq()).isZero();

    // 真人成员不允许创建成员会话
    when(orgFacade.findMemberById("team-1", "m-human-1"))
        .thenReturn(Optional.of(sampleHumanMember("m-human-1", "team-1")));
    assertThatThrownBy(() -> service.ensureMemberSession("ts-1", "m-human-1"))
        .isInstanceOf(BizException.class)
        .extracting("errorCode")
        .isEqualTo(CommonErrorCode.COMMON_4221);
  }

  @Test
  void updateProviderSessionIdBindsAndPersistsValue() {
    MemberSessionEntity entity = sampleMemberSessionEntity("ms-1", "ts-1", "m-agent-1", "ACTIVE");
    when(memberSessionMapper.selectById("ms-1")).thenReturn(entity);
    when(memberSessionMapper.updateById(any(MemberSessionEntity.class))).thenReturn(1);

    MemberSessionDto updated = service.updateProviderSessionId("ms-1", "acp-session-99");

    assertThat(updated.providerSessionId()).isEqualTo("acp-session-99");
    verify(memberSessionMapper).updateById(entity);
  }

  @Test
  void advanceConsumedSeqIsStrictlyMonotonicAndIgnoresStaleSeq() {
    MemberSessionEntity entity = sampleMemberSessionEntity("ms-1", "ts-1", "m-agent-1", "ACTIVE");
    entity.setConsumedSeq(10L);
    when(memberSessionMapper.selectById("ms-1")).thenReturn(entity);
    when(memberSessionMapper.updateById(any(MemberSessionEntity.class))).thenReturn(1);

    // 推进到更大序号
    MemberSessionDto advanced = service.advanceConsumedSeq("ms-1", 15L);
    assertThat(advanced.consumedSeq()).isEqualTo(15L);
    assertThat(advanced.lastTurnAt()).isEqualTo(LocalDateTime.ofInstant(FIXED_INSTANT, SHANGHAI));
    verify(memberSessionMapper).updateById(entity);

    // 传入相等或更小序号时保持幂等不回退、不写库
    MemberSessionEntity current = sampleMemberSessionEntity("ms-2", "ts-1", "m-agent-1", "ACTIVE");
    current.setConsumedSeq(15L);
    when(memberSessionMapper.selectById("ms-2")).thenReturn(current);

    MemberSessionDto unchanged = service.advanceConsumedSeq("ms-2", 12L);
    assertThat(unchanged.consumedSeq()).isEqualTo(15L);
    verify(memberSessionMapper, never()).updateById(current);

    // 负数序号直接报错
    assertThatThrownBy(() -> service.advanceConsumedSeq("ms-2", -1L))
        .isInstanceOf(BizException.class)
        .extracting("errorCode")
        .isEqualTo(CommonErrorCode.COMMON_4000);
  }

  @Test
  void issueMcpCredentialStoresOnlySha256HashAndWorkerIdAndValidatesSuccessfully() {
    MemberSessionEntity memberSession =
        sampleMemberSessionEntity("ms-1", "ts-1", "m-agent-1", "ACTIVE");
    TeamSessionEntity teamSession = sampleTeamSessionEntity("ts-1", "team-1", "ACTIVE");
    when(memberSessionMapper.selectById("ms-1")).thenReturn(memberSession);
    when(memberSessionMapper.updateById(any(MemberSessionEntity.class))).thenReturn(1);

    IssuedMcpCredentialDto issued =
        service.issueMcpCredential("ms-1", "worker-node-1", Duration.ofMinutes(30));

    assertThat(issued.rawToken()).startsWith(McpCredentialToken.TOKEN_PREFIX);
    assertThat(issued.workerId()).isEqualTo("worker-node-1");
    assertThat(issued.expiresAt()).isEqualTo(issued.issuedAt().plusMinutes(30));

    // 数据库中仅保存 SHA-256 哈希与 workerId，不存明文
    String expectedHash = McpCredentialToken.sha256Hex(issued.rawToken());
    assertThat(memberSession.getMcpCredentialHash()).isEqualTo(expectedHash);
    assertThat(memberSession.getMcpCredentialHash()).doesNotContain(issued.rawToken());
    assertThat(memberSession.getCredentialWorkerId()).isEqualTo("worker-node-1");
    assertThat(memberSession.getCredentialRevokedAt()).isNull();

    // 正确 token + 一致 holder workerId 校验通过
    when(memberSessionMapper.selectOne(any())).thenReturn(memberSession);
    when(teamSessionMapper.selectById("ts-1")).thenReturn(teamSession);

    McpCredentialPrincipalDto principal =
        service.validateMcpCredential(issued.rawToken(), "worker-node-1");

    assertThat(principal.memberSessionId()).isEqualTo("ms-1");
    assertThat(principal.teamSessionId()).isEqualTo("ts-1");
    assertThat(principal.teamId()).isEqualTo("team-1");
    assertThat(principal.teamMemberId()).isEqualTo("m-agent-1");
    assertThat(principal.workerId()).isEqualTo("worker-node-1");
  }

  @Test
  void validateMcpCredentialThrowsMcp4031OnMismatchExpiredRevokedOrInactive() {
    String rawToken = McpCredentialToken.generateRawToken();
    String hash = McpCredentialToken.sha256Hex(rawToken);
    LocalDateTime now = LocalDateTime.ofInstant(FIXED_INSTANT, SHANGHAI);

    MemberSessionEntity entity = sampleMemberSessionEntity("ms-1", "ts-1", "m-agent-1", "ACTIVE");
    entity.setMcpCredentialHash(hash);
    entity.setCredentialWorkerId("worker-1");
    entity.setCredentialIssuedAt(now.minusMinutes(5));
    entity.setCredentialExpiresAt(now.plusMinutes(25));
    TeamSessionEntity activeTeamSession = sampleTeamSessionEntity("ts-1", "team-1", "ACTIVE");

    when(memberSessionMapper.selectOne(any())).thenReturn(entity);
    when(teamSessionMapper.selectById("ts-1")).thenReturn(activeTeamSession);

    // 1. 持有者 workerId 不一致（R24）-> MCP_4031
    assertThatThrownBy(() -> service.validateMcpCredential(rawToken, "worker-2"))
        .isInstanceOf(BizException.class)
        .extracting("errorCode")
        .isEqualTo(TeamsErrorCode.MCP_4031);

    // 2. 凭证已过期 -> MCP_4031
    entity.setCredentialExpiresAt(now.minusSeconds(1));
    assertThatThrownBy(() -> service.validateMcpCredential(rawToken, "worker-1"))
        .isInstanceOf(BizException.class)
        .extracting("errorCode")
        .isEqualTo(TeamsErrorCode.MCP_4031);
    entity.setCredentialExpiresAt(now.plusMinutes(25));

    // 3. 凭证已吊销 -> MCP_4031
    entity.setCredentialRevokedAt(now.minusSeconds(1));
    assertThatThrownBy(() -> service.validateMcpCredential(rawToken, "worker-1"))
        .isInstanceOf(BizException.class)
        .extracting("errorCode")
        .isEqualTo(TeamsErrorCode.MCP_4031);
    entity.setCredentialRevokedAt(null);

    // 4. 成员会话非 ACTIVE -> MCP_4031
    entity.setStatus(MemberSessionStatus.PAUSED.name());
    assertThatThrownBy(() -> service.validateMcpCredential(rawToken, "worker-1"))
        .isInstanceOf(BizException.class)
        .extracting("errorCode")
        .isEqualTo(TeamsErrorCode.MCP_4031);
    entity.setStatus(MemberSessionStatus.ACTIVE.name());

    // 5. 协作会话非 ACTIVE -> MCP_4031
    when(teamSessionMapper.selectById("ts-1"))
        .thenReturn(sampleTeamSessionEntity("ts-1", "team-1", "ARCHIVED"));
    assertThatThrownBy(() -> service.validateMcpCredential(rawToken, "worker-1"))
        .isInstanceOf(BizException.class)
        .extracting("errorCode")
        .isEqualTo(TeamsErrorCode.MCP_4031);

    // 6. 令牌未命中或空入参 -> MCP_4031
    when(memberSessionMapper.selectOne(any())).thenReturn(null);
    assertThatThrownBy(() -> service.validateMcpCredential(rawToken, "worker-1"))
        .isInstanceOf(BizException.class)
        .extracting("errorCode")
        .isEqualTo(TeamsErrorCode.MCP_4031);
    assertThatThrownBy(() -> service.validateMcpCredential(" ", "worker-1"))
        .isInstanceOf(BizException.class)
        .extracting("errorCode")
        .isEqualTo(TeamsErrorCode.MCP_4031);
  }

  @Test
  void revokeCredentialIfHolderChangedRevokesOnlyWhenWorkerDiffers() {
    MemberSessionEntity entity = sampleMemberSessionEntity("ms-1", "ts-1", "m-agent-1", "ACTIVE");
    entity.setMcpCredentialHash(McpCredentialToken.sha256Hex("cimi_mcp_old"));
    entity.setCredentialWorkerId("worker-old");
    when(memberSessionMapper.selectById("ms-1")).thenReturn(entity);
    when(memberSessionMapper.updateById(any(MemberSessionEntity.class))).thenReturn(1);

    // 持有者未变化：不作废
    boolean sameHolderRevoked = service.revokeCredentialIfHolderChanged("ms-1", "worker-old");
    assertThat(sameHolderRevoked).isFalse();
    assertThat(entity.getMcpCredentialHash()).isNotNull();
    verify(memberSessionMapper, never()).updateById(entity);

    // 持有者变更：立即作废旧凭证（R24）
    boolean changedRevoked = service.revokeCredentialIfHolderChanged("ms-1", "worker-new");
    assertThat(changedRevoked).isTrue();
    assertThat(entity.getMcpCredentialHash()).isNull();
    assertThat(entity.getCredentialWorkerId()).isNull();
    assertThat(entity.getCredentialRevokedAt())
        .isEqualTo(LocalDateTime.ofInstant(FIXED_INSTANT, SHANGHAI));
    verify(memberSessionMapper).updateById(entity);
  }

  @Test
  void onTeamMemberRemovedRevokesAllMemberSessionCredentialsAndClosesSessions() {
    MemberSessionEntity s1 = sampleMemberSessionEntity("ms-1", "ts-1", "m-agent-1", "ACTIVE");
    s1.setMcpCredentialHash(McpCredentialToken.sha256Hex("token-1"));
    s1.setCredentialWorkerId("worker-1");

    MemberSessionEntity s2 = sampleMemberSessionEntity("ms-2", "ts-2", "m-agent-1", "PAUSED");
    s2.setMcpCredentialHash(McpCredentialToken.sha256Hex("token-2"));
    s2.setCredentialWorkerId("worker-2");

    when(memberSessionMapper.selectList(any())).thenReturn(List.of(s1, s2));
    when(memberSessionMapper.updateById(any(MemberSessionEntity.class))).thenReturn(1);

    TeamMemberRemovedEvent event =
        TeamMemberRemovedEvent.of(
            "team-1", "prj-1", "m-agent-1", "AGENT", null, "agent-def-1", "u-owner", "成员移出团队");

    service.onTeamMemberRemoved(event);

    ArgumentCaptor<MemberSessionEntity> captor = ArgumentCaptor.forClass(MemberSessionEntity.class);
    verify(memberSessionMapper, org.mockito.Mockito.times(2)).updateById(captor.capture());

    for (MemberSessionEntity updated : captor.getAllValues()) {
      assertThat(updated.getMcpCredentialHash()).isNull();
      assertThat(updated.getCredentialWorkerId()).isNull();
      assertThat(updated.getCredentialRevokedAt())
          .isEqualTo(LocalDateTime.ofInstant(FIXED_INSTANT, SHANGHAI));
      assertThat(updated.getStatus()).isEqualTo(MemberSessionStatus.CLOSED.name());
      assertThat(updated.getIsolatedReason()).isEqualTo("成员移出团队");
    }
  }

  private static TeamSummaryDto sampleTeam(String teamId) {
    LocalDateTime now = LocalDateTime.ofInstant(FIXED_INSTANT, SHANGHAI);
    return new TeamSummaryDto(
        teamId, "prj-1", "研发团队", "desc", null, "ACTIVE", "u-1", "tv-1", "def-1", "conv-1", false,
        null, 1, 2L, now, now);
  }

  private static CollabDefinitionDto sampleCollabDefinition() {
    return new CollabDefinitionDto(
        "def-1",
        "def-ver-1",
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

  private static TeamMemberDto sampleAgentMember(
      String memberId, String teamId, String agentDefId) {
    return new TeamMemberDto(
        memberId,
        teamId,
        "AGENT",
        null,
        agentDefId,
        "Coder Agent",
        "MEMBER",
        false,
        "负责编码",
        "ACTIVE",
        LocalDateTime.ofInstant(FIXED_INSTANT, SHANGHAI),
        null,
        0);
  }

  private static TeamMemberDto sampleHumanMember(String memberId, String teamId) {
    return new TeamMemberDto(
        memberId,
        teamId,
        "HUMAN",
        "u-1",
        null,
        "Alice",
        "OWNER",
        true,
        "负责人",
        "ACTIVE",
        LocalDateTime.ofInstant(FIXED_INSTANT, SHANGHAI),
        null,
        0);
  }

  private static AgentProfileDto sampleAgentProfile(String agentDefId) {
    LocalDateTime now = LocalDateTime.ofInstant(FIXED_INSTANT, SHANGHAI);
    return new AgentProfileDto(
        agentDefId,
        "Coder",
        "desc",
        null,
        "OPENCODE_ACP",
        "ACTIVE",
        2,
        1,
        "claude-sonnet",
        "instructions",
        "{}",
        "[]",
        "{}",
        true,
        now,
        now);
  }

  private static TeamSessionEntity sampleTeamSessionEntity(
      String id, String teamId, String status) {
    TeamSessionEntity entity = new TeamSessionEntity();
    entity.setId(id);
    entity.setTeamId(teamId);
    entity.setKind(TeamSessionKind.DISCUSSION.name());
    entity.setTeamVersionId("tv-1");
    entity.setCollabDefinitionVersionId("def-ver-1");
    entity.setSnapshot("{}");
    entity.setConversationId("conv-1");
    entity.setStatus(status);
    entity.setAgentTurnCount(0);
    entity.setVersion(0);
    return entity;
  }

  private static MemberSessionEntity sampleMemberSessionEntity(
      String id, String teamSessionId, String memberId, String status) {
    MemberSessionEntity entity = new MemberSessionEntity();
    entity.setId(id);
    entity.setTeamSessionId(teamSessionId);
    entity.setTeamMemberId(memberId);
    entity.setAgentDefinitionVersionId("agent-def-1:v2");
    entity.setProviderCode("OPENCODE_ACP");
    entity.setStatus(status);
    entity.setConsumedSeq(0L);
    entity.setVersion(0);
    return entity;
  }
}
