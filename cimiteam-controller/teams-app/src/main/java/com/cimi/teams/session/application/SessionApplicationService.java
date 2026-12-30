package com.cimi.teams.session.application;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.cimi.teams.agent.api.AgentFacade;
import com.cimi.teams.agent.api.AgentProfileDto;
import com.cimi.teams.definition.api.DefinitionFacade;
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
import com.cimi.teams.session.api.SessionFacade;
import com.cimi.teams.session.api.TeamSessionDto;
import com.cimi.teams.session.domain.McpCredentialToken;
import com.cimi.teams.session.domain.MemberSessionStatus;
import com.cimi.teams.session.domain.TeamSessionKind;
import com.cimi.teams.session.domain.TeamSessionStatus;
import com.cimi.teams.session.infrastructure.MemberSessionEntity;
import com.cimi.teams.session.infrastructure.MemberSessionMapper;
import com.cimi.teams.session.infrastructure.TeamSessionEntity;
import com.cimi.teams.session.infrastructure.TeamSessionMapper;
import com.cimi.teams.task.api.TaskWorkflow;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 协作会话与成员会话应用服务，实现 {@link SessionFacade} 对外契约。
 *
 * <p>负责 Team Session 与 Member Session 幂等创建与复用、Provider Session 绑定、R19 {@code consumed_seq} 单调推进、R24
 * MCP 短期凭证签发/校验/换主作废，以及监听 {@link TeamMemberRemovedEvent} 立即吊销被移除成员的全部 MCP 凭证。
 */
@Service
public class SessionApplicationService implements SessionFacade {

  private static final ZoneId BEIJING_ZONE = ZoneId.of("Asia/Shanghai");
  private static final String EMPTY_JSON_OBJECT = "{}";
  private static final String MEMBER_TYPE_AGENT = "AGENT";
  private static final String MEMBER_STATUS_REMOVED = "REMOVED";
  private static final String DEFAULT_REMOVED_REASON = "MEMBER_REMOVED";
  private static final String DEFAULT_VERSION_PLACEHOLDER = "v1";
  private static final List<String> REUSABLE_MEMBER_STATUSES =
      List.of(MemberSessionStatus.ACTIVE.name(), MemberSessionStatus.PAUSED.name());

  private final TaskWorkflow workflows;
  private final TeamSessionMapper teamSessionMapper;
  private final MemberSessionMapper memberSessionMapper;
  private final OrgFacade orgFacade;
  private final DefinitionFacade definitionFacade;
  private final AgentFacade agentFacade;
  private final Clock clock;

  /**
   * 构造会话应用服务（Spring 默认注入入口，使用北京时间时钟）。
   *
   * @param teamSessionMapper 协作会话 Mapper
   * @param memberSessionMapper 成员会话 Mapper
   * @param orgFacade 组织与团队门面
   * @param definitionFacade 协作定义门面
   * @param agentFacade Agent 定义门面
   */
  @Autowired
  public SessionApplicationService(
      TaskWorkflow workflows,
      TeamSessionMapper teamSessionMapper,
      MemberSessionMapper memberSessionMapper,
      OrgFacade orgFacade,
      DefinitionFacade definitionFacade,
      AgentFacade agentFacade) {
    this(
        workflows,
        teamSessionMapper,
        memberSessionMapper,
        orgFacade,
        definitionFacade,
        agentFacade,
        Clock.system(BEIJING_ZONE));
  }

  /**
   * 构造会话应用服务（支持注入自定义时钟，便于单元测试确定性校验 TTL）。
   *
   * @param teamSessionMapper 协作会话 Mapper
   * @param memberSessionMapper 成员会话 Mapper
   * @param orgFacade 组织与团队门面
   * @param definitionFacade 协作定义门面
   * @param agentFacade Agent 定义门面
   * @param clock 时钟实例
   */
  SessionApplicationService(
      TaskWorkflow workflows,
      TeamSessionMapper teamSessionMapper,
      MemberSessionMapper memberSessionMapper,
      OrgFacade orgFacade,
      DefinitionFacade definitionFacade,
      AgentFacade agentFacade,
      Clock clock) {
    this.workflows = workflows;
    this.teamSessionMapper =
        Objects.requireNonNull(teamSessionMapper, "teamSessionMapper must not be null");
    this.memberSessionMapper =
        Objects.requireNonNull(memberSessionMapper, "memberSessionMapper must not be null");
    this.orgFacade = Objects.requireNonNull(orgFacade, "orgFacade must not be null");
    this.definitionFacade =
        Objects.requireNonNull(definitionFacade, "definitionFacade must not be null");
    this.agentFacade = Objects.requireNonNull(agentFacade, "agentFacade must not be null");
    this.clock = Objects.requireNonNull(clock, "clock must not be null");
  }

  @Override
  @Transactional(rollbackFor = Exception.class)
  public TeamSessionDto ensureTeamSession(
      String teamId, String kind, String conversationId, String rootTaskId) {
    String normalizedTeamId = requireNonBlank(teamId, "teamId");
    String normalizedConversationId = requireNonBlank(conversationId, "conversationId");
    TeamSessionKind sessionKind = parseTeamSessionKind(kind);

    if (sessionKind == TeamSessionKind.TASK && (rootTaskId == null || rootTaskId.isBlank())) {
      throw new BizException(CommonErrorCode.COMMON_4000, "TASK 类型协作会话必须提供 rootTaskId");
    }

    TeamSessionEntity existing =
        findExistingTeamSession(
            normalizedTeamId, sessionKind, normalizedConversationId, rootTaskId);
    if (existing == null) {
      teamSessionMapper.lockConversation(
          "SESSION:" + normalizedTeamId + ":" + normalizedConversationId);
      existing =
          findExistingTeamSession(
              normalizedTeamId, sessionKind, normalizedConversationId, rootTaskId);
    }
    if (existing != null) {
      if (!normalizedTeamId.equals(existing.getTeamId())
          || !normalizedConversationId.equals(existing.getConversationId()))
        throw new BizException(CommonErrorCode.COMMON_4090, "任务会话不匹配");
      return toTeamSessionDto(existing);
    }

    TeamSummaryDto team = orgFacade.requireActiveTeam(normalizedTeamId);
    var root =
        sessionKind == TeamSessionKind.TASK
            ? workflows.rootForConversation(normalizedTeamId, normalizedConversationId)
            : java.util.Optional.<TaskWorkflow.Root>empty();
    if (sessionKind == TeamSessionKind.TASK
        && (root.isEmpty() || !root.get().id().equals(rootTaskId.trim())))
      throw new BizException(CommonErrorCode.COMMON_4090, "根任务与会话不匹配");
    String version =
        root.map(TaskWorkflow.Root::versionId)
            .orElseGet(
                () -> definitionFacade.getEffectiveDefinitionForTeam(normalizedTeamId).versionId());

    TeamSessionEntity entity = new TeamSessionEntity();
    entity.setTeamId(normalizedTeamId);
    entity.setKind(sessionKind.name());
    entity.setTeamVersionId(
        team.currentVersionId() != null && !team.currentVersionId().isBlank()
            ? team.currentVersionId()
            : DEFAULT_VERSION_PLACEHOLDER);
    entity.setCollabDefinitionVersionId(version);
    entity.setSnapshot(EMPTY_JSON_OBJECT);
    entity.setRootTaskId(rootTaskId != null && !rootTaskId.isBlank() ? rootTaskId.trim() : null);
    entity.setConversationId(normalizedConversationId);
    entity.setStatus(TeamSessionStatus.ACTIVE.name());
    entity.setAgentTurnCount(0);
    entity.setVersion(0);
    teamSessionMapper.insert(entity);

    return toTeamSessionDto(entity);
  }

  @Override
  public List<TeamSessionDto> listTeamSessions(String teamId) {
    String normalizedTeamId = requireNonBlank(teamId, "teamId");
    List<TeamSessionEntity> entities =
        teamSessionMapper.selectList(
            new LambdaQueryWrapper<TeamSessionEntity>()
                .eq(TeamSessionEntity::getTeamId, normalizedTeamId)
                .orderByDesc(TeamSessionEntity::getCreateTime));
    return entities.stream().map(SessionApplicationService::toTeamSessionDto).toList();
  }

  @Override
  @Transactional(rollbackFor = Exception.class)
  public MemberSessionDto ensureMemberSession(String teamSessionId, String teamMemberId) {
    String normalizedTeamSessionId = requireNonBlank(teamSessionId, "teamSessionId");
    String normalizedMemberId = requireNonBlank(teamMemberId, "teamMemberId");

    MemberSessionEntity existing =
        findReusableMemberSession(normalizedTeamSessionId, normalizedMemberId);
    if (existing != null) {
      return toMemberSessionDto(existing);
    }

    TeamSessionEntity teamSession = teamSessionMapper.selectById(normalizedTeamSessionId);
    if (teamSession == null) {
      throw new BizException(CommonErrorCode.COMMON_4040, "协作会话不存在");
    }

    TeamMemberDto member =
        orgFacade
            .findMemberById(teamSession.getTeamId(), normalizedMemberId)
            .orElseThrow(() -> new BizException(CommonErrorCode.COMMON_4040, "团队成员不存在"));

    if (!MEMBER_TYPE_AGENT.equals(member.memberType())) {
      throw new BizException(CommonErrorCode.COMMON_4221, "仅允许为 Agent 成员创建成员会话");
    }
    if (MEMBER_STATUS_REMOVED.equals(member.status())) {
      throw new BizException(CommonErrorCode.COMMON_4221, "已移除的成员无法创建成员会话");
    }

    AgentProfileDto profile =
        agentFacade
            .findActiveProfile(member.agentDefinitionId())
            .orElseThrow(() -> new BizException(TeamsErrorCode.TEAM_4225, "Agent 定义不存在或已停用"));

    MemberSessionEntity entity = new MemberSessionEntity();
    entity.setTeamSessionId(normalizedTeamSessionId);
    entity.setTeamMemberId(normalizedMemberId);
    entity.setAgentDefinitionVersionId(profile.id() + ":v" + profile.currentVersionNo());
    entity.setProviderCode(profile.providerCode());
    entity.setStatus(MemberSessionStatus.ACTIVE.name());
    entity.setConsumedSeq(0L);
    entity.setVersion(0);
    memberSessionMapper.insert(entity);

    return toMemberSessionDto(entity);
  }

  @Override
  public Optional<MemberSessionDto> findMemberSessionById(String memberSessionId) {
    if (memberSessionId == null || memberSessionId.isBlank()) {
      return Optional.empty();
    }
    return Optional.ofNullable(memberSessionMapper.selectById(memberSessionId.trim()))
        .map(SessionApplicationService::toMemberSessionDto);
  }

  @Override
  public Optional<MemberSessionDto> findMemberSessionByTeamAndMember(
      String teamSessionId, String teamMemberId) {
    if (teamSessionId == null
        || teamSessionId.isBlank()
        || teamMemberId == null
        || teamMemberId.isBlank()) {
      return Optional.empty();
    }
    return Optional.ofNullable(findReusableMemberSession(teamSessionId.trim(), teamMemberId.trim()))
        .map(SessionApplicationService::toMemberSessionDto);
  }

  @Override
  @Transactional(rollbackFor = Exception.class)
  public MemberSessionDto updateProviderSessionId(
      String memberSessionId, String providerSessionId) {
    String normalizedId = requireNonBlank(memberSessionId, "memberSessionId");
    String normalizedProviderSessionId = requireNonBlank(providerSessionId, "providerSessionId");

    MemberSessionEntity entity = requireMemberSession(normalizedId);
    entity.setProviderSessionId(normalizedProviderSessionId);
    memberSessionMapper.updateById(entity);
    return toMemberSessionDto(entity);
  }

  @Override
  @Transactional(rollbackFor = Exception.class)
  public MemberSessionDto advanceConsumedSeq(String memberSessionId, long newConsumedSeq) {
    String normalizedId = requireNonBlank(memberSessionId, "memberSessionId");
    if (newConsumedSeq < 0L) {
      throw new BizException(CommonErrorCode.COMMON_4000, "consumedSeq 不能为负数");
    }

    MemberSessionEntity entity = requireMemberSession(normalizedId);
    long currentSeq = entity.getConsumedSeq() == null ? 0L : entity.getConsumedSeq();
    if (McpCredentialToken.canAdvanceConsumedSeq(currentSeq, newConsumedSeq)) {
      entity.setConsumedSeq(newConsumedSeq);
      entity.setLastTurnAt(now());
      memberSessionMapper.updateById(entity);
    }
    return toMemberSessionDto(entity);
  }

  @Override
  @Transactional(rollbackFor = Exception.class)
  public IssuedMcpCredentialDto issueMcpCredential(
      String memberSessionId, String workerId, Duration ttl) {
    String normalizedId = requireNonBlank(memberSessionId, "memberSessionId");
    String normalizedWorkerId = requireNonBlank(workerId, "workerId");
    Duration resolvedTtl = parseTtl(ttl);

    MemberSessionEntity entity = requireMemberSession(normalizedId);
    if (!isMemberSessionActive(entity)) {
      throw new BizException(TeamsErrorCode.MB_4221, "成员会话未处于活跃状态，无法签发 MCP 凭证");
    }

    String rawToken = McpCredentialToken.generateRawToken();
    String tokenHash = McpCredentialToken.sha256Hex(rawToken);
    LocalDateTime issuedAt = now();
    LocalDateTime expiresAt = issuedAt.plus(resolvedTtl);

    // 覆盖旧凭证哈希并绑定新 Worker ID，旧凭证立即失效（R24）
    entity.setMcpCredentialHash(tokenHash);
    entity.setCredentialWorkerId(normalizedWorkerId);
    entity.setCredentialIssuedAt(issuedAt);
    entity.setCredentialExpiresAt(expiresAt);
    entity.setCredentialRevokedAt(null);
    memberSessionMapper.updateById(entity);

    return new IssuedMcpCredentialDto(
        entity.getId(),
        entity.getTeamSessionId(),
        entity.getTeamMemberId(),
        normalizedWorkerId,
        rawToken,
        issuedAt,
        expiresAt);
  }

  @Override
  public McpCredentialPrincipalDto validateMcpCredential(
      String rawToken, String expectedHolderWorkerId) {
    if (rawToken == null || rawToken.isBlank()) {
      throw new BizException(TeamsErrorCode.MCP_4031, "MCP 凭证不能为空");
    }
    if (expectedHolderWorkerId != null && expectedHolderWorkerId.isBlank()) {
      throw new BizException(TeamsErrorCode.MCP_4031, "租约持有者标识不能为空白");
    }

    String tokenHash = McpCredentialToken.sha256Hex(rawToken.trim());
    MemberSessionEntity entity =
        memberSessionMapper.selectOne(
            new LambdaQueryWrapper<MemberSessionEntity>()
                .eq(MemberSessionEntity::getMcpCredentialHash, tokenHash)
                .last("LIMIT 1"));

    if (entity == null
        || !McpCredentialToken.constantTimeEqualsHash(entity.getMcpCredentialHash(), tokenHash)) {
      throw new BizException(TeamsErrorCode.MCP_4031, "MCP 凭证无效");
    }
    if (McpCredentialToken.isRevoked(entity.getCredentialRevokedAt())) {
      throw new BizException(TeamsErrorCode.MCP_4031, "MCP 凭证已吊销");
    }
    if (McpCredentialToken.isExpired(
        entity.getCredentialExpiresAt(), entity.getCredentialIssuedAt(), now())) {
      throw new BizException(TeamsErrorCode.MCP_4031, "MCP 凭证已过期");
    }
    if (!isMemberSessionActive(entity)) {
      throw new BizException(TeamsErrorCode.MCP_4031, "成员会话非活跃状态");
    }
    if (expectedHolderWorkerId != null
        && !McpCredentialToken.isWorkerBound(
            entity.getCredentialWorkerId(), expectedHolderWorkerId.trim())) {
      throw new BizException(TeamsErrorCode.MCP_4031, "MCP 凭证绑定 Worker 与当前租约持有者不一致");
    }

    TeamSessionEntity teamSession = teamSessionMapper.selectById(entity.getTeamSessionId());
    if (teamSession == null || !isTeamSessionActive(teamSession)) {
      throw new BizException(TeamsErrorCode.MCP_4031, "所属协作会话不存在或已关闭");
    }

    return new McpCredentialPrincipalDto(
        entity.getId(),
        entity.getTeamSessionId(),
        teamSession.getTeamId(),
        entity.getTeamMemberId(),
        entity.getCredentialWorkerId(),
        entity.getProviderCode(),
        entity.getCredentialExpiresAt());
  }

  @Override
  @Transactional(rollbackFor = Exception.class)
  public void revokeMcpCredential(String memberSessionId) {
    String normalizedId = requireNonBlank(memberSessionId, "memberSessionId");
    MemberSessionEntity entity = requireMemberSession(normalizedId);
    clearCredential(entity, now());
    memberSessionMapper.updateById(entity);
  }

  @Override
  @Transactional(rollbackFor = Exception.class)
  public boolean revokeCredentialIfHolderChanged(String memberSessionId, String newWorkerId) {
    String normalizedId = requireNonBlank(memberSessionId, "memberSessionId");
    String normalizedNewWorkerId = requireNonBlank(newWorkerId, "newWorkerId");

    MemberSessionEntity entity = memberSessionMapper.selectById(normalizedId);
    if (entity == null) {
      return false;
    }
    String existingWorkerId = entity.getCredentialWorkerId();
    boolean hasActiveCredential =
        entity.getMcpCredentialHash() != null
            && existingWorkerId != null
            && !existingWorkerId.isBlank()
            && !McpCredentialToken.isRevoked(entity.getCredentialRevokedAt());

    if (!hasActiveCredential || existingWorkerId.equals(normalizedNewWorkerId)) {
      return false;
    }

    clearCredential(entity, now());
    memberSessionMapper.updateById(entity);
    return true;
  }

  /**
   * 监听团队成员移除事件，立即吊销该成员全部会话的 MCP 凭证并关闭成员会话（R24 / TM-022）。
   *
   * @param event 团队成员移除领域事件
   */
  @EventListener
  @Transactional(rollbackFor = Exception.class)
  public void onTeamMemberRemoved(TeamMemberRemovedEvent event) {
    if (event == null || event.memberId() == null || event.memberId().isBlank()) {
      return;
    }

    List<MemberSessionEntity> sessions =
        memberSessionMapper.selectList(
            new LambdaQueryWrapper<MemberSessionEntity>()
                .eq(MemberSessionEntity::getTeamMemberId, event.memberId().trim()));
    if (sessions.isEmpty()) {
      return;
    }

    LocalDateTime revokedAt = now();
    String reason =
        (event.reason() != null && !event.reason().isBlank())
            ? event.reason().trim()
            : DEFAULT_REMOVED_REASON;

    for (MemberSessionEntity session : sessions) {
      clearCredential(session, revokedAt);
      session.setStatus(MemberSessionStatus.CLOSED.name());
      session.setIsolatedReason(reason);
      memberSessionMapper.updateById(session);
    }
  }

  private TeamSessionEntity findExistingTeamSession(
      String teamId, TeamSessionKind kind, String conversationId, String rootTaskId) {
    if (kind == TeamSessionKind.TASK) {
      return teamSessionMapper.selectOne(
          new LambdaQueryWrapper<TeamSessionEntity>()
              .eq(TeamSessionEntity::getRootTaskId, rootTaskId.trim())
              .last("LIMIT 1"));
    }
    return teamSessionMapper.selectOne(
        new LambdaQueryWrapper<TeamSessionEntity>()
            .eq(TeamSessionEntity::getTeamId, teamId)
            .eq(TeamSessionEntity::getKind, kind.name())
            .eq(TeamSessionEntity::getConversationId, conversationId)
            .eq(TeamSessionEntity::getStatus, TeamSessionStatus.ACTIVE.name())
            .last("LIMIT 1"));
  }

  private MemberSessionEntity findReusableMemberSession(String teamSessionId, String teamMemberId) {
    return memberSessionMapper.selectOne(
        new LambdaQueryWrapper<MemberSessionEntity>()
            .eq(MemberSessionEntity::getTeamSessionId, teamSessionId)
            .eq(MemberSessionEntity::getTeamMemberId, teamMemberId)
            .in(MemberSessionEntity::getStatus, REUSABLE_MEMBER_STATUSES)
            .last("LIMIT 1"));
  }

  private MemberSessionEntity requireMemberSession(String memberSessionId) {
    MemberSessionEntity entity = memberSessionMapper.selectById(memberSessionId);
    if (entity == null) {
      throw new BizException(CommonErrorCode.COMMON_4040, "成员会话不存在");
    }
    return entity;
  }

  private static void clearCredential(MemberSessionEntity entity, LocalDateTime revokedAt) {
    entity.setMcpCredentialHash(null);
    entity.setCredentialWorkerId(null);
    entity.setCredentialRevokedAt(revokedAt);
  }

  private static boolean isMemberSessionActive(MemberSessionEntity entity) {
    if (entity.getStatus() == null || entity.getStatus().isBlank()) {
      return false;
    }
    try {
      return MemberSessionStatus.fromCode(entity.getStatus()).canAcceptMcpCall();
    } catch (IllegalArgumentException ex) {
      return false;
    }
  }

  private static boolean isTeamSessionActive(TeamSessionEntity entity) {
    if (entity.getStatus() == null || entity.getStatus().isBlank()) {
      return false;
    }
    try {
      return TeamSessionStatus.fromCode(entity.getStatus()).isActive();
    } catch (IllegalArgumentException ex) {
      return false;
    }
  }

  private static TeamSessionKind parseTeamSessionKind(String kind) {
    try {
      return TeamSessionKind.fromCode(kind);
    } catch (IllegalArgumentException ex) {
      throw new BizException(CommonErrorCode.COMMON_4000, "非法的协作会话类型: " + kind);
    }
  }

  private static Duration parseTtl(Duration ttl) {
    try {
      return McpCredentialToken.resolveTtl(ttl);
    } catch (IllegalArgumentException ex) {
      throw new BizException(CommonErrorCode.COMMON_4000, ex.getMessage());
    }
  }

  private static String requireNonBlank(String value, String fieldName) {
    if (value == null || value.isBlank()) {
      throw new BizException(CommonErrorCode.COMMON_4000, fieldName + " 不能为空");
    }
    return value.trim();
  }

  private LocalDateTime now() {
    return LocalDateTime.now(clock);
  }

  private static TeamSessionDto toTeamSessionDto(TeamSessionEntity entity) {
    return new TeamSessionDto(
        entity.getId(),
        entity.getTeamId(),
        entity.getKind(),
        entity.getTeamVersionId(),
        entity.getCollabDefinitionVersionId(),
        entity.getSnapshot(),
        entity.getRootTaskId(),
        entity.getConversationId(),
        entity.getStatus(),
        entity.getAgentTurnCount() == null ? 0 : entity.getAgentTurnCount(),
        entity.getClosedAt(),
        entity.getVersion(),
        entity.getCreateTime(),
        entity.getUpdateTime());
  }

  private static MemberSessionDto toMemberSessionDto(MemberSessionEntity entity) {
    return new MemberSessionDto(
        entity.getId(),
        entity.getTeamSessionId(),
        entity.getTeamMemberId(),
        entity.getAgentDefinitionVersionId(),
        entity.getProviderCode(),
        entity.getProviderSessionId(),
        entity.getStatus(),
        entity.getPausedReason(),
        entity.getCredentialWorkerId(),
        entity.getCredentialIssuedAt(),
        entity.getCredentialExpiresAt(),
        entity.getCredentialRevokedAt(),
        entity.getConsumedSeq() == null ? 0L : entity.getConsumedSeq(),
        entity.getLastTurnAt(),
        entity.getIsolatedReason(),
        entity.getVersion(),
        entity.getCreateTime(),
        entity.getUpdateTime());
  }

  @Override
  @Transactional(rollbackFor = Exception.class)
  public TeamSessionDto forMessage(String team, String conversation, String sessionId) {
    if (sessionId != null && !sessionId.isBlank()) {
      return findTeamSessionById(sessionId)
          .filter(
              s ->
                  team.equals(s.teamId())
                      && conversation.equals(s.conversationId())
                      && "ACTIVE".equals(s.status()))
          .orElseThrow(() -> new BizException(CommonErrorCode.COMMON_4090, "协作会话不匹配或已关闭"));
    }
    var root = workflows.rootForConversation(team, conversation);
    var resolved =
        ensureTeamSession(
            team,
            root.isPresent() ? "TASK" : "DISCUSSION",
            conversation,
            root.map(TaskWorkflow.Root::id).orElse(null));
    if (!"ACTIVE".equals(resolved.status()))
      throw new BizException(CommonErrorCode.COMMON_4090, "协作会话已关闭");
    return resolved;
  }

  @Override
  public Optional<TeamSessionDto> findTeamSessionById(String id) {
    return Optional.ofNullable(teamSessionMapper.selectById(id))
        .map(SessionApplicationService::toTeamSessionDto);
  }
}
