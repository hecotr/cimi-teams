package com.cimi.teams.guard.application;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.cimi.teams.approval.api.ApprovalFacade;
import com.cimi.teams.approval.api.CreateHumanTodoCommand;
import com.cimi.teams.approval.api.HumanTodoDto;
import com.cimi.teams.definition.api.DefinitionFacade;
import com.cimi.teams.definition.api.GuardPolicyDto;
import com.cimi.teams.guard.api.GuardCheckCommand;
import com.cimi.teams.guard.api.GuardCheckResultDto;
import com.cimi.teams.guard.api.GuardEventDto;
import com.cimi.teams.guard.api.GuardFacade;
import com.cimi.teams.guard.api.GuardViolatedEvent;
import com.cimi.teams.guard.domain.GuardAction;
import com.cimi.teams.guard.domain.GuardCheckResult;
import com.cimi.teams.guard.domain.GuardEvaluationRules;
import com.cimi.teams.guard.domain.GuardViolationType;
import com.cimi.teams.guard.infrastructure.GuardEventEntity;
import com.cimi.teams.guard.infrastructure.GuardEventMapper;
import com.cimi.teams.guard.infrastructure.PingPongCounterStore;
import com.cimi.teams.org.api.OrgFacade;
import com.cimi.teams.org.api.TeamSummaryDto;
import com.cimi.teams.platform.core.error.BizException;
import com.cimi.teams.platform.core.error.CommonErrorCode;
import com.cimi.teams.platform.core.id.IdGenerator;
import com.cimi.teams.session.api.SessionFacade;
import com.cimi.teams.task.api.TaskFacade;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

/**
 * 防护模块应用服务（实现 {@link GuardFacade}）。
 *
 * <p>编排 R25 链式唤醒深度校验、R27 任务暂停/取消围栏拦截、AG-044 成员往返滑动时间窗检测与 BG-007 团队并发准入校验；超限时落库 {@code
 * gd_guard_event}、发布 {@link GuardViolatedEvent}，并在深度或往返超限时通过 {@link ApprovalFacade} 为团队负责人创建 {@code
 * GUARD_CONTINUE} 确认待办。
 */
@Service
public class GuardApplicationService implements GuardFacade {

  private static final Logger log = LoggerFactory.getLogger(GuardApplicationService.class);

  private static final String SYSTEM_OPERATOR = "system";
  private static final String TODO_KIND_GUARD_CONTINUE = "GUARD_CONTINUE";
  private static final String TARGET_TYPE_GUARD_EVENT = "GUARD_EVENT";

  private final SessionFacade sessions;
  private final DefinitionFacade definitionFacade;
  private final TaskFacade taskFacade;
  private final ApprovalFacade approvalFacade;
  private final OrgFacade orgFacade;
  private final GuardEventMapper guardEventMapper;
  private final PingPongCounterStore pingPongCounterStore;
  private final ApplicationEventPublisher eventPublisher;
  private final ObjectMapper objectMapper;

  /**
   * Spring 自动装配构造器。
   *
   * @param definitionFacade 协作定义门面
   * @param taskFacade 任务门面
   * @param approvalFacade 待办与审批门面
   * @param orgFacade 团队组织门面
   * @param guardEventMapper 防护事件 Mapper
   * @param pingPongCounterStore 往返滑动时间窗计数器
   * @param eventPublisher Spring 领域事件发布器
   * @param objectMapperProvider 可选 Jackson 3 ObjectMapper
   */
  @Autowired
  public GuardApplicationService(
      SessionFacade sessions,
      DefinitionFacade definitionFacade,
      TaskFacade taskFacade,
      ApprovalFacade approvalFacade,
      OrgFacade orgFacade,
      GuardEventMapper guardEventMapper,
      PingPongCounterStore pingPongCounterStore,
      ApplicationEventPublisher eventPublisher,
      ObjectProvider<ObjectMapper> objectMapperProvider) {
    this(
        sessions,
        definitionFacade,
        taskFacade,
        approvalFacade,
        orgFacade,
        guardEventMapper,
        pingPongCounterStore,
        eventPublisher,
        objectMapperProvider.getIfAvailable(() -> JsonMapper.builder().build()));
  }

  /**
   * 单元测试友好构造器。
   *
   * @param definitionFacade 协作定义门面
   * @param taskFacade 任务门面
   * @param approvalFacade 待办与审批门面
   * @param orgFacade 团队组织门面
   * @param guardEventMapper 防护事件 Mapper
   * @param pingPongCounterStore 往返滑动时间窗计数器
   * @param eventPublisher Spring 领域事件发布器
   * @param objectMapper Jackson 3 ObjectMapper
   */
  public GuardApplicationService(
      SessionFacade sessions,
      DefinitionFacade definitionFacade,
      TaskFacade taskFacade,
      ApprovalFacade approvalFacade,
      OrgFacade orgFacade,
      GuardEventMapper guardEventMapper,
      PingPongCounterStore pingPongCounterStore,
      ApplicationEventPublisher eventPublisher,
      ObjectMapper objectMapper) {
    this.sessions = sessions;
    this.definitionFacade =
        Objects.requireNonNull(definitionFacade, "definitionFacade must not be null");
    this.taskFacade = Objects.requireNonNull(taskFacade, "taskFacade must not be null");
    this.approvalFacade = Objects.requireNonNull(approvalFacade, "approvalFacade must not be null");
    this.orgFacade = Objects.requireNonNull(orgFacade, "orgFacade must not be null");
    this.guardEventMapper =
        Objects.requireNonNull(guardEventMapper, "guardEventMapper must not be null");
    this.pingPongCounterStore =
        Objects.requireNonNull(pingPongCounterStore, "pingPongCounterStore must not be null");
    this.eventPublisher = Objects.requireNonNull(eventPublisher, "eventPublisher must not be null");
    this.objectMapper = Objects.requireNonNull(objectMapper, "objectMapper must not be null");
  }

  @Override
  @Transactional(rollbackFor = Exception.class)
  public GuardCheckResultDto checkWakeupAdmission(GuardCheckCommand command) {
    if (command == null || command.teamId().isBlank() || command.teamSessionId().isBlank()) {
      throw new BizException(CommonErrorCode.COMMON_4000, "teamId 与 teamSessionId 不能为空");
    }

    GuardPolicyDto policy =
        sessions
            .findTeamSessionById(command.teamSessionId())
            .map(
                s ->
                    definitionFacade
                        .versionForTeam(command.teamId(), s.collabDefinitionVersionId())
                        .guardPolicy())
            .orElseGet(() -> definitionFacade.getEffectiveGuardPolicy(command.teamId()));

    // 1. R27 任务暂停/取消围栏校验：链式唤醒 (chainDepth > 0) 一律拒绝并落 gd_guard_event
    if (command.taskId() != null && !command.taskId().isBlank() && command.chainDepth() > 0) {
      boolean pausedOrCancelled = taskFacade.isTaskPausedOrCancelled(command.taskId());
      GuardCheckResult fenceResult =
          GuardEvaluationRules.evaluateTaskFence(pausedOrCancelled, command.chainDepth());
      if (!fenceResult.allowed()) {
        return handleViolation(command, fenceResult, Map.of("taskId", command.taskId()));
      }
    }

    // 2. R25 链式唤醒深度校验
    GuardCheckResult depthResult =
        GuardEvaluationRules.evaluateChainDepth(command.chainDepth(), policy.maxChainDepth());
    if (!depthResult.allowed()) {
      Map<String, Object> extra = new LinkedHashMap<>();
      extra.put("chainDepth", command.chainDepth());
      extra.put("maxChainDepth", policy.maxChainDepth());
      return handleViolation(command, depthResult, extra);
    }

    // 3. AG-044 成员间往返轮次滑动时间窗校验（仅在链式唤醒且有明确发送者与目标成员时计数）
    if (command.chainDepth() > 0
        && command.senderMemberId() != null
        && !command.senderMemberId().isBlank()) {
      for (String targetMemberId : command.targetMemberIds()) {
        if (targetMemberId == null
            || targetMemberId.isBlank()
            || targetMemberId.equals(command.senderMemberId())) {
          continue;
        }
        String pairKey =
            GuardEvaluationRules.canonicalMemberPairKey(command.senderMemberId(), targetMemberId);
        long turns =
            pingPongCounterStore.incrementAndGet(
                command.teamSessionId(), pairKey, policy.pingPongWindowSeconds());
        GuardCheckResult pingPongResult =
            GuardEvaluationRules.evaluatePingPong(turns, policy.maxPingPongTurns());
        if (!pingPongResult.allowed()) {
          Map<String, Object> extra = new LinkedHashMap<>();
          extra.put("memberPair", pairKey);
          extra.put("pingPongTurns", turns);
          extra.put("maxPingPongTurns", policy.maxPingPongTurns());
          extra.put("windowSeconds", policy.pingPongWindowSeconds());
          return handleViolation(command, pingPongResult, extra);
        }
      }
    }

    // 4. BG-007 团队并发准入校验
    GuardCheckResult concurrencyResult =
        GuardEvaluationRules.evaluateConcurrency(
            command.activeConcurrentTurns(), policy.maxConcurrentTurnsPerTeam());
    if (!concurrencyResult.allowed()) {
      Map<String, Object> extra = new LinkedHashMap<>();
      extra.put("activeConcurrentTurns", command.activeConcurrentTurns());
      extra.put("maxConcurrentTurnsPerTeam", policy.maxConcurrentTurnsPerTeam());
      return handleViolation(command, concurrencyResult, extra);
    }

    return new GuardCheckResultDto(true, null, null, null);
  }

  @Override
  @Transactional(rollbackFor = Exception.class)
  public GuardEventDto recordGuardViolation(
      String teamId,
      String teamSessionId,
      String rule,
      String action,
      String subjectJson,
      String todoId) {
    if (teamId == null || teamId.isBlank() || teamSessionId == null || teamSessionId.isBlank()) {
      throw new BizException(CommonErrorCode.COMMON_4000, "teamId 与 teamSessionId 不能为空");
    }
    if (rule == null || rule.isBlank() || action == null || action.isBlank()) {
      throw new BizException(CommonErrorCode.COMMON_4000, "rule 与 action 不能为空");
    }

    String guardEventId = IdGenerator.nextId();
    LocalDateTime now = LocalDateTime.now();
    GuardEventEntity entity =
        buildEntity(
            guardEventId,
            teamId,
            teamSessionId,
            rule,
            action,
            (subjectJson == null || subjectJson.isBlank()) ? "{}" : subjectJson,
            todoId,
            now);
    guardEventMapper.insert(entity);

    eventPublisher.publishEvent(
        GuardViolatedEvent.of(
            guardEventId, teamId, teamSessionId, null, rule, action, rule, todoId));
    return toDto(entity);
  }

  @Override
  public List<GuardEventDto> listGuardEvents(String teamId, int limit) {
    if (teamId == null || teamId.isBlank()) {
      throw new BizException(CommonErrorCode.COMMON_4000, "teamId 不能为空");
    }
    int effectiveLimit = GuardEvaluationRules.clampLimit(limit);
    LambdaQueryWrapper<GuardEventEntity> query =
        new LambdaQueryWrapper<GuardEventEntity>()
            .eq(GuardEventEntity::getTeamId, teamId)
            .orderByDesc(GuardEventEntity::getCreateTime)
            .last("LIMIT " + effectiveLimit);
    return guardEventMapper.selectList(query).stream().map(GuardApplicationService::toDto).toList();
  }

  private GuardCheckResultDto handleViolation(
      GuardCheckCommand command, GuardCheckResult checkResult, Map<String, Object> extraDetails) {
    GuardViolationType violationType = checkResult.violationType();
    String guardEventId = IdGenerator.nextId();
    String subjectJson =
        buildSubjectJson(command, violationType, checkResult.reason(), extraDetails);
    String todoId = null;

    if (violationType.requiresHumanContinueTodo()) {
      todoId =
          createGuardContinueTodoIfOwnerPresent(command, guardEventId, checkResult, subjectJson);
    }

    LocalDateTime now = LocalDateTime.now();
    GuardEventEntity entity =
        buildEntity(
            guardEventId,
            command.teamId(),
            command.teamSessionId(),
            violationType.dbRuleCode(),
            GuardAction.BLOCK.name(),
            subjectJson,
            todoId,
            now);
    guardEventMapper.insert(entity);

    eventPublisher.publishEvent(
        GuardViolatedEvent.of(
            guardEventId,
            command.teamId(),
            command.teamSessionId(),
            command.taskId(),
            violationType.name(),
            GuardAction.BLOCK.name(),
            checkResult.reason(),
            todoId));

    log.info(
        "Guard blocked wakeup: teamId={}, sessionId={}, violation={}, todoId={}",
        command.teamId(),
        command.teamSessionId(),
        violationType,
        todoId);

    return new GuardCheckResultDto(false, violationType.name(), checkResult.reason(), todoId);
  }

  private String createGuardContinueTodoIfOwnerPresent(
      GuardCheckCommand command,
      String guardEventId,
      GuardCheckResult checkResult,
      String subjectJson) {
    Optional<String> ownerUserId =
        orgFacade
            .findTeamById(command.teamId())
            .map(TeamSummaryDto::ownerUserId)
            .filter(id -> !id.isBlank());
    if (ownerUserId.isEmpty()) {
      log.warn(
          "Skip creating GUARD_CONTINUE todo because team owner not found: teamId={}",
          command.teamId());
      return null;
    }

    String title = "防循环拦截确认：" + checkResult.reason();
    CreateHumanTodoCommand todoCmd =
        new CreateHumanTodoCommand(
            TODO_KIND_GUARD_CONTINUE,
            title,
            subjectJson,
            command.teamId(),
            command.teamSessionId(),
            command.taskId(),
            TARGET_TYPE_GUARD_EVENT,
            guardEventId,
            null,
            command.senderMemberId(),
            null,
            ownerUserId.get(),
            ownerUserId.get(),
            null,
            null,
            SYSTEM_OPERATOR);
    HumanTodoDto created = approvalFacade.createTodo(todoCmd);
    return created == null ? null : created.id();
  }

  private String buildSubjectJson(
      GuardCheckCommand command,
      GuardViolationType violationType,
      String reason,
      Map<String, Object> extraDetails) {
    Map<String, Object> subject = new LinkedHashMap<>();
    subject.put("violationType", violationType.name());
    subject.put("reason", reason);
    subject.put("conversationId", command.conversationId());
    subject.put("messageId", command.messageId());
    subject.put("taskId", command.taskId());
    subject.put("senderMemberId", command.senderMemberId());
    subject.put("targetMemberIds", command.targetMemberIds());
    subject.put("chainDepth", command.chainDepth());
    if (extraDetails != null && !extraDetails.isEmpty()) {
      subject.putAll(extraDetails);
    }
    try {
      return objectMapper.writeValueAsString(subject);
    } catch (Exception ex) {
      log.warn("Failed to serialize guard subject json, fallback to minimal json", ex);
      return "{\"violationType\":\"" + violationType.name() + "\"}";
    }
  }

  private static GuardEventEntity buildEntity(
      String id,
      String teamId,
      String teamSessionId,
      String rule,
      String action,
      String subjectJson,
      String todoId,
      LocalDateTime now) {
    GuardEventEntity entity = new GuardEventEntity();
    entity.setId(id);
    entity.setTeamId(teamId);
    entity.setTeamSessionId(teamSessionId);
    entity.setRule(rule);
    entity.setAction(action);
    entity.setSubject(subjectJson);
    entity.setTodoId(todoId);
    entity.setResolved(Boolean.FALSE);
    entity.setIsDelete(0);
    entity.setCreateBy(SYSTEM_OPERATOR);
    entity.setUpdateBy(SYSTEM_OPERATOR);
    entity.setCreateTime(now);
    entity.setUpdateTime(now);
    return entity;
  }

  private static GuardEventDto toDto(GuardEventEntity entity) {
    return new GuardEventDto(
        entity.getId(),
        entity.getTeamId(),
        entity.getTeamSessionId(),
        entity.getRule(),
        entity.getAction(),
        entity.getSubject(),
        entity.getTodoId(),
        Boolean.TRUE.equals(entity.getResolved()),
        entity.getCreateTime());
  }
}
