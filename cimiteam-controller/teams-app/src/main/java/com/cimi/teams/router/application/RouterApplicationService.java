package com.cimi.teams.router.application;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.cimi.teams.definition.api.CollabDefinitionDto;
import com.cimi.teams.definition.api.DefinitionFacade;
import com.cimi.teams.definition.api.RoutingPolicyDto;
import com.cimi.teams.guard.api.GuardCheckCommand;
import com.cimi.teams.guard.api.GuardCheckResultDto;
import com.cimi.teams.guard.api.GuardFacade;
import com.cimi.teams.im.api.MessageCreatedEvent;
import com.cimi.teams.org.api.OrgFacade;
import com.cimi.teams.org.api.TeamMemberDto;
import com.cimi.teams.platform.core.error.BizException;
import com.cimi.teams.platform.core.error.CommonErrorCode;
import com.cimi.teams.platform.core.id.IdGenerator;
import com.cimi.teams.router.api.RouteDecidedEvent;
import com.cimi.teams.router.api.RouteDecisionDto;
import com.cimi.teams.router.api.RouteMessageCommand;
import com.cimi.teams.router.api.RouterFacade;
import com.cimi.teams.router.domain.DeterministicRoutingEngine;
import com.cimi.teams.router.domain.RouteAction;
import com.cimi.teams.router.domain.RouteDecision;
import com.cimi.teams.router.domain.RoutePath;
import com.cimi.teams.router.domain.RouteRuleCode;
import com.cimi.teams.router.domain.RoutingContext;
import com.cimi.teams.router.domain.RoutingMention;
import com.cimi.teams.router.infrastructure.RouteDecisionEntity;
import com.cimi.teams.router.infrastructure.RouteDecisionMapper;
import com.cimi.teams.session.api.SessionFacade;
import java.time.LocalDateTime;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

/**
 * 确定性路由模块应用服务（实现 {@link RouterFacade}）。
 *
 * <p>监听 {@link MessageCreatedEvent} 自动执行确定性规则路由，调用 {@link GuardFacade} 完成唤醒准入检查，持久化 {@code
 * rt_route_decision} 并发布 {@link RouteDecidedEvent} 供 {@code mailbox} 模块写入 Agent 待办。
 */
@Service
public class RouterApplicationService implements RouterFacade {

  private static final Logger log = LoggerFactory.getLogger(RouterApplicationService.class);

  private static final String SYSTEM_OPERATOR = "system";
  private static final String MEMBER_TYPE_AGENT = "AGENT";
  private static final String MEMBER_STATUS_ACTIVE = "ACTIVE";
  private static final TypeReference<List<String>> STRING_LIST_TYPE = new TypeReference<>() {};

  private final SessionFacade sessions;
  private final RoundtableTurns turns;
  private final ModelRouting modelRouting;
  private final DefinitionFacade definitionFacade;
  private final OrgFacade orgFacade;
  private final GuardFacade guardFacade;
  private final RouteDecisionMapper routeDecisionMapper;
  private final ApplicationEventPublisher eventPublisher;
  private final ObjectMapper objectMapper;

  /**
   * Spring 自动装配构造器。
   *
   * @param definitionFacade 协作定义门面
   * @param orgFacade 团队组织门面
   * @param guardFacade 防护门面
   * @param routeDecisionMapper 路由决策 Mapper
   * @param eventPublisher Spring 领域事件发布器
   * @param objectMapperProvider 可选 Jackson 3 ObjectMapper
   */
  @Autowired
  public RouterApplicationService(
      SessionFacade sessions,
      RoundtableTurns turns,
      ModelRouting modelRouting,
      DefinitionFacade definitionFacade,
      OrgFacade orgFacade,
      GuardFacade guardFacade,
      RouteDecisionMapper routeDecisionMapper,
      ApplicationEventPublisher eventPublisher,
      ObjectProvider<ObjectMapper> objectMapperProvider) {
    this(
        sessions,
        turns,
        modelRouting,
        definitionFacade,
        orgFacade,
        guardFacade,
        routeDecisionMapper,
        eventPublisher,
        objectMapperProvider.getIfAvailable(() -> JsonMapper.builder().build()));
  }

  /**
   * 单元测试友好构造器。
   *
   * @param definitionFacade 协作定义门面
   * @param orgFacade 团队组织门面
   * @param guardFacade 防护门面
   * @param routeDecisionMapper 路由决策 Mapper
   * @param eventPublisher Spring 领域事件发布器
   * @param objectMapper Jackson 3 ObjectMapper
   */
  public RouterApplicationService(
      SessionFacade sessions,
      RoundtableTurns turns,
      ModelRouting modelRouting,
      DefinitionFacade definitionFacade,
      OrgFacade orgFacade,
      GuardFacade guardFacade,
      RouteDecisionMapper routeDecisionMapper,
      ApplicationEventPublisher eventPublisher,
      ObjectMapper objectMapper) {
    this.sessions = sessions;
    this.turns = turns;
    this.modelRouting = modelRouting;
    this.definitionFacade =
        Objects.requireNonNull(definitionFacade, "definitionFacade must not be null");
    this.orgFacade = Objects.requireNonNull(orgFacade, "orgFacade must not be null");
    this.guardFacade = Objects.requireNonNull(guardFacade, "guardFacade must not be null");
    this.routeDecisionMapper =
        Objects.requireNonNull(routeDecisionMapper, "routeDecisionMapper must not be null");
    this.eventPublisher = Objects.requireNonNull(eventPublisher, "eventPublisher must not be null");
    this.objectMapper = Objects.requireNonNull(objectMapper, "objectMapper must not be null");
  }

  /**
   * 监听 IM 消息创建领域事件，自动触发确定性路由与 Guard 准入校验。
   *
   * @param event 消息创建事件
   */
  @EventListener
  @Transactional(rollbackFor = Exception.class)
  public void onMessageCreated(MessageCreatedEvent event) {
    if (event == null) {
      return;
    }
    RouteMessageCommand command =
        new RouteMessageCommand(
            event.conversationId(),
            event.teamId(),
            null,
            null,
            event.messageId(),
            event.senderMemberId(),
            event.senderType(),
            event.interactionMode(),
            null,
            event.agentReadable(),
            event.mentions(),
            event.chainDepth(),
            0);
    String text =
        "TEXT".equals(event.messageType()) && event.replyToMessageId() == null
            ? event.contentText()
            : null;
    routeMessage(command, text);
  }

  @Override
  @Transactional(rollbackFor = Exception.class)
  public RouteDecisionDto routeMessage(RouteMessageCommand command) {
    return routeMessage(command, null);
  }

  private RouteDecisionDto routeMessage(RouteMessageCommand command, String text) {
    if (command == null
        || command.conversationId().isBlank()
        || command.teamId().isBlank()
        || command.messageId().isBlank()) {
      throw new BizException(CommonErrorCode.COMMON_4000, "conversationId、teamId 与 messageId 不能为空");
    }

    // 按 messageId 幂等：已有决策直接返回，不重复落库或重复发事件
    RouteDecisionEntity existing =
        routeDecisionMapper.selectOne(
            new LambdaQueryWrapper<RouteDecisionEntity>()
                .eq(RouteDecisionEntity::getMessageId, command.messageId())
                .last("LIMIT 1"));
    if (existing != null) {
      return toDto(existing);
    }

    var session =
        sessions.forMessage(command.teamId(), command.conversationId(), command.teamSessionId());
    CollabDefinitionDto definition =
        definitionFacade.versionForTeam(command.teamId(), session.collabDefinitionVersionId());
    String taskId = command.taskId() == null ? session.rootTaskId() : command.taskId();
    RoutingPolicyDto routingPolicy =
        definition != null && definition.routingPolicy() != null
            ? definition.routingPolicy()
            : new RoutingPolicyDto(true, true, true);
    String ruleVersion = definition == null ? "v1" : "v" + definition.versionNo();

    List<TeamMemberDto> activeMembers = orgFacade.listActiveMembers(command.teamId());
    Set<String> activeAgentIds = new LinkedHashSet<>();
    String activeAgentLeaderId = null;
    if (activeMembers != null) {
      for (TeamMemberDto member : activeMembers) {
        if (member != null
            && MEMBER_TYPE_AGENT.equalsIgnoreCase(member.memberType())
            && MEMBER_STATUS_ACTIVE.equalsIgnoreCase(member.status())) {
          activeAgentIds.add(member.id());
          if (member.leader() && activeAgentLeaderId == null) {
            activeAgentLeaderId = member.id();
          }
        }
      }
    }

    List<RoutingMention> domainMentions =
        command.mentions().stream()
            .map(m -> new RoutingMention(m.targetType(), m.targetMemberId()))
            .toList();

    RoutingContext routingContext =
        new RoutingContext(
            command.senderType(),
            command.senderMemberId(),
            command.interactionMode(),
            command.causationType(),
            command.agentReadable(),
            domainMentions,
            activeAgentIds,
            activeAgentLeaderId,
            routingPolicy.explicitMentionEnabled(),
            routingPolicy.leaderDefaultForHumanEnabled(),
            routingPolicy.fastAskDegradedToNormal());

    boolean roundtable = definition != null && "ROUNDTABLE".equals(definition.mode());
    RouteDecision decision =
        DeterministicRoutingEngine.decide(
            routingContext,
            roundtable ? null : text,
            "TASK".equals(session.kind()) && session.rootTaskId() != null);
    if (roundtable) {
      decision = turns.route(session, routingContext, decision);
    } else if (decision.ruleCode() == RouteRuleCode.LEADER_DEFAULT
        && "NORMAL".equals(command.interactionMode())
        && text != null
        && !text.isBlank()) {
      decision = modelRouting.refine(text, activeMembers, routingContext, decision);
    }

    String effectiveTeamSessionId = session.id();

    boolean blockedByGuard = false;
    RoutePath finalPath = decision.path();
    RouteRuleCode finalRuleCode = decision.ruleCode();
    List<String> finalTargets = decision.targetMemberIds();
    String finalReason = decision.reason();

    if (decision.action() == RouteAction.WAKE_AGENTS && !decision.targetMemberIds().isEmpty()) {
      GuardCheckResultDto guardResult =
          guardFacade.checkWakeupAdmission(
              new GuardCheckCommand(
                  command.teamId(),
                  effectiveTeamSessionId,
                  command.conversationId(),
                  taskId,
                  command.messageId(),
                  command.senderMemberId(),
                  decision.targetMemberIds(),
                  command.chainDepth(),
                  command.activeConcurrentTurns()));
      if (!guardResult.allowed()) {
        if (decision.ruleCode() == RouteRuleCode.ROUNDTABLE_TURN) turns.blocked(session.id());
        blockedByGuard = true;
        finalPath = RoutePath.NONE;
        finalRuleCode = RouteRuleCode.GUARD_BLOCKED;
        finalTargets = List.of();
        finalReason = guardResult.reason() != null ? guardResult.reason() : "Guard 拦截本次 Agent 唤醒";
      }
    }

    String decisionId = IdGenerator.nextId();
    LocalDateTime now = LocalDateTime.now();
    RouteDecisionEntity entity = new RouteDecisionEntity();
    entity.setId(decisionId);
    entity.setMessageId(command.messageId());
    entity.setConversationId(command.conversationId());
    entity.setTeamSessionId(effectiveTeamSessionId);
    entity.setPath(finalPath.name());
    entity.setTargets(serializeTargets(finalTargets));
    entity.setRuleCode(finalRuleCode.name());
    entity.setRuleVersion(ruleVersion);
    entity.setReason(finalReason);
    entity.setBlockedByGuard(blockedByGuard);
    entity.setIsDelete(0);
    entity.setCreateBy(SYSTEM_OPERATOR);
    entity.setUpdateBy(SYSTEM_OPERATOR);
    entity.setCreateTime(now);
    entity.setUpdateTime(now);
    routeDecisionMapper.insert(entity);

    eventPublisher.publishEvent(
        RouteDecidedEvent.of(
            decisionId,
            command.conversationId(),
            command.messageId(),
            command.teamId(),
            effectiveTeamSessionId,
            taskId,
            finalTargets,
            command.chainDepth(),
            finalRuleCode.name(),
            blockedByGuard));

    log.debug(
        "Routed message: messageId={}, ruleCode={}, targets={}, blockedByGuard={}",
        command.messageId(),
        finalRuleCode,
        finalTargets,
        blockedByGuard);

    return toDto(entity);
  }

  @Override
  public List<RouteDecisionDto> listRouteDecisions(String conversationId, int limit) {
    if (conversationId == null || conversationId.isBlank()) {
      throw new BizException(CommonErrorCode.COMMON_4000, "conversationId 不能为空");
    }
    int effectiveLimit = DeterministicRoutingEngine.clampLimit(limit);
    LambdaQueryWrapper<RouteDecisionEntity> query =
        new LambdaQueryWrapper<RouteDecisionEntity>()
            .eq(RouteDecisionEntity::getConversationId, conversationId)
            .orderByDesc(RouteDecisionEntity::getCreateTime)
            .last("LIMIT " + effectiveLimit);
    return routeDecisionMapper.selectList(query).stream().map(this::toDto).toList();
  }

  private String serializeTargets(List<String> targets) {
    try {
      return objectMapper.writeValueAsString(targets == null ? List.of() : targets);
    } catch (Exception ex) {
      log.warn("Failed to serialize route targets json, fallback to empty array", ex);
      return "[]";
    }
  }

  private List<String> deserializeTargets(String targetsJson) {
    if (targetsJson == null || targetsJson.isBlank()) {
      return List.of();
    }
    try {
      List<String> parsed = objectMapper.readValue(targetsJson, STRING_LIST_TYPE);
      return parsed == null ? List.of() : List.copyOf(parsed);
    } catch (Exception ex) {
      log.warn("Failed to deserialize route targets json: {}", targetsJson, ex);
      return List.of();
    }
  }

  private RouteDecisionDto toDto(RouteDecisionEntity entity) {
    List<String> targets = deserializeTargets(entity.getTargets());
    boolean blocked = Boolean.TRUE.equals(entity.getBlockedByGuard());
    String action =
        (!blocked && !targets.isEmpty() && RoutePath.SLOW.name().equals(entity.getPath()))
            ? RouteAction.WAKE_AGENTS.name()
            : RouteAction.NONE.name();
    return new RouteDecisionDto(
        entity.getId(),
        entity.getMessageId(),
        entity.getConversationId(),
        entity.getTeamSessionId(),
        action,
        entity.getPath(),
        targets,
        entity.getRuleCode(),
        entity.getRuleVersion(),
        entity.getReason(),
        blocked,
        entity.getCreateTime());
  }
}
