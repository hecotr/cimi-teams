package com.cimi.teams.approval.application;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.cimi.teams.agent.api.AgentFacade;
import com.cimi.teams.approval.api.AcceptanceRecordDto;
import com.cimi.teams.approval.api.ApprovalFacade;
import com.cimi.teams.approval.api.CreateHumanTodoCommand;
import com.cimi.teams.approval.api.DecideTodoCommand;
import com.cimi.teams.approval.api.HumanTodoDto;
import com.cimi.teams.approval.api.SubmitAcceptanceCommand;
import com.cimi.teams.approval.api.TodoCreatedEvent;
import com.cimi.teams.approval.api.TodoDecidedEvent;
import com.cimi.teams.approval.api.TodoSummaryDto;
import com.cimi.teams.approval.api.TodoVoidedEvent;
import com.cimi.teams.approval.api.VerificationRequested;
import com.cimi.teams.approval.domain.AcceptanceStatus;
import com.cimi.teams.approval.domain.HumanTodoStatus;
import com.cimi.teams.approval.domain.HumanTodoType;
import com.cimi.teams.approval.domain.TodoDecidedVia;
import com.cimi.teams.approval.domain.TodoDecisionValue;
import com.cimi.teams.approval.domain.TodoDomainRules;
import com.cimi.teams.approval.infrastructure.AcceptanceRecordEntity;
import com.cimi.teams.approval.infrastructure.AcceptanceRecordMapper;
import com.cimi.teams.approval.infrastructure.ApprovalDecisionEntity;
import com.cimi.teams.approval.infrastructure.ApprovalDecisionMapper;
import com.cimi.teams.approval.infrastructure.HumanTodoEntity;
import com.cimi.teams.approval.infrastructure.HumanTodoMapper;
import com.cimi.teams.notification.api.NotificationFacade;
import com.cimi.teams.notification.api.SendNotificationCommand;
import com.cimi.teams.org.api.OrgFacade;
import com.cimi.teams.org.api.TeamSummaryDto;
import com.cimi.teams.platform.core.error.BizException;
import com.cimi.teams.platform.core.error.CommonErrorCode;
import com.cimi.teams.platform.core.error.TeamsErrorCode;
import com.cimi.teams.platform.core.id.IdGenerator;
import com.cimi.teams.platform.core.response.CursorPageResponse;
import com.cimi.teams.workspace.api.WorkspaceFacade;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.core.JacksonException;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

/**
 * 审批、统一真人待办与人工验收应用服务（实现 {@link ApprovalFacade} 与 TD 一期全用例）。
 *
 * <p>核心职责：
 *
 * <ul>
 *   <li>创建统一真人待办并经 {@link NotificationFacade} 发送站内提醒，发布 {@link TodoCreatedEvent}
 *   <li>多入口唯一决定 CAS 并发控制：已作废/过期抛 {@code TODO_4221}（R21），已处理/并发竞争失败抛 {@code TODO_4091}
 *   <li>工具权限待办决定后同步回调 {@link AgentFacade#recordHumanDecision} 并发布 {@link TodoDecidedEvent}
 *   <li>Activation 终态同事务批量作废 {@code OPEN} 待办并写 {@code void_reason='ACTIVATION_ENDED'}（R21）
 *   <li>绑定 {@code artifact_version_id} 的人工验收记录（TD-033 ~ 037）并回调 {@link
 *       WorkspaceFacade#markArtifactVersionAcceptance}
 *   <li>逾期扫描标记 {@code EXPIRED} 与 {@code escalated_at} 并通知升级人/团队负责人（TD-006）
 * </ul>
 */
@Service
public class ApprovalApplicationService implements ApprovalFacade {

  private static final ZoneId BEIJING_ZONE = ZoneId.of("Asia/Shanghai");
  private static final String SYSTEM_ACTOR = "system";
  private static final String EMPTY_JSON_OBJECT = "{}";
  private static final String VERIFICATION = "VERIFICATION";
  private static final String DEFAULT_ACCEPTANCE_PURPOSE = "DELIVERY";
  private static final String ACCEPTANCE_METHOD_MANUAL = "MANUAL";
  private static final String ACCEPTANCE_METHOD_SELF = "SELF";
  private static final String TARGET_TYPE_ACCEPTANCE_RECORD = "ACCEPTANCE_RECORD";
  private static final String NOTIFY_CATEGORY_TODO = "TODO";
  private static final String NOTIFY_CATEGORY_APPROVAL = "APPROVAL";
  private static final String NOTIFY_TYPE_TODO_ASSIGNED = "TODO_ASSIGNED";
  private static final String NOTIFY_TYPE_TODO_OVERDUE_ESCALATED = "TODO_OVERDUE_ESCALATED";
  private static final String NOTIFY_PRIORITY_HIGH = "HIGH";
  private static final String NOTIFY_PRIORITY_URGENT = "URGENT";
  private static final String NOTIFY_REF_TYPE_TODO = "TODO";
  private static final String TODO_LINK_PREFIX = "/todos/";
  private static final int INITIAL_VERSION = 0;
  private static final int FIRST_ROUND = 1;
  private static final TypeReference<List<String>> STRING_LIST_TYPE = new TypeReference<>() {};

  private final HumanTodoMapper humanTodoMapper;
  private final ApprovalDecisionMapper approvalDecisionMapper;
  private final AcceptanceRecordMapper acceptanceRecordMapper;
  private final NotificationFacade notificationFacade;
  private final AgentFacade agentFacade;
  private final WorkspaceFacade workspaceFacade;
  private final OrgFacade orgFacade;
  private final ApplicationEventPublisher eventPublisher;
  private final ObjectMapper objectMapper;

  /**
   * Spring 自动装配构造器。
   *
   * @param humanTodoMapper 待办 Mapper
   * @param approvalDecisionMapper 审批决定审计 Mapper
   * @param acceptanceRecordMapper 验收记录 Mapper
   * @param notificationFacade 站内通知门面
   * @param agentFacade Agent 权限门面
   * @param workspaceFacade Workspace 产物门面
   * @param orgFacade 团队组织门面
   * @param eventPublisher 领域事件发布器
   * @param objectMapperProvider 可选 Jackson 3 ObjectMapper
   */
  @Autowired
  public ApprovalApplicationService(
      HumanTodoMapper humanTodoMapper,
      ApprovalDecisionMapper approvalDecisionMapper,
      AcceptanceRecordMapper acceptanceRecordMapper,
      NotificationFacade notificationFacade,
      AgentFacade agentFacade,
      WorkspaceFacade workspaceFacade,
      OrgFacade orgFacade,
      ApplicationEventPublisher eventPublisher,
      ObjectProvider<ObjectMapper> objectMapperProvider) {
    this(
        humanTodoMapper,
        approvalDecisionMapper,
        acceptanceRecordMapper,
        notificationFacade,
        agentFacade,
        workspaceFacade,
        orgFacade,
        eventPublisher,
        objectMapperProvider.getIfAvailable(ObjectMapper::new));
  }

  /**
   * 显式依赖构造器（便于单元测试直接注入）。
   *
   * @param humanTodoMapper 待办 Mapper
   * @param approvalDecisionMapper 审批决定审计 Mapper
   * @param acceptanceRecordMapper 验收记录 Mapper
   * @param notificationFacade 站内通知门面
   * @param agentFacade Agent 权限门面
   * @param workspaceFacade Workspace 产物门面
   * @param orgFacade 团队组织门面
   * @param eventPublisher 领域事件发布器
   * @param objectMapper Jackson 3 ObjectMapper
   */
  public ApprovalApplicationService(
      HumanTodoMapper humanTodoMapper,
      ApprovalDecisionMapper approvalDecisionMapper,
      AcceptanceRecordMapper acceptanceRecordMapper,
      NotificationFacade notificationFacade,
      AgentFacade agentFacade,
      WorkspaceFacade workspaceFacade,
      OrgFacade orgFacade,
      ApplicationEventPublisher eventPublisher,
      ObjectMapper objectMapper) {
    this.humanTodoMapper = Objects.requireNonNull(humanTodoMapper);
    this.approvalDecisionMapper = Objects.requireNonNull(approvalDecisionMapper);
    this.acceptanceRecordMapper = Objects.requireNonNull(acceptanceRecordMapper);
    this.notificationFacade = Objects.requireNonNull(notificationFacade);
    this.agentFacade = Objects.requireNonNull(agentFacade);
    this.workspaceFacade = Objects.requireNonNull(workspaceFacade);
    this.orgFacade = Objects.requireNonNull(orgFacade);
    this.eventPublisher = Objects.requireNonNull(eventPublisher);
    this.objectMapper = objectMapper == null ? new ObjectMapper() : objectMapper;
  }

  @Override
  @Transactional(rollbackFor = Exception.class)
  public void cancelTaskRequests(String teamId, List<String> taskIds, String actor) {
    var now = LocalDateTime.now(BEIJING_ZONE);
    var pending =
        humanTodoMapper.selectList(
            new LambdaQueryWrapper<HumanTodoEntity>()
                .eq(HumanTodoEntity::getTeamId, teamId)
                .in(HumanTodoEntity::getTaskId, taskIds)
                .eq(HumanTodoEntity::getStatus, HumanTodoStatus.OPEN.name())
                .in(
                    HumanTodoEntity::getKind,
                    HumanTodoType.TASK_ACCEPTANCE.name(),
                    HumanTodoType.GENERAL_APPROVAL.name()));
    for (var todo : pending) {
      if (humanTodoMapper.voidOpenById(todo.getId(), "TASK_CANCELLED", actor, now) != 1) continue;
      if (HumanTodoType.TASK_ACCEPTANCE.name().equals(todo.getKind())) {
        var record = acceptanceRecordMapper.selectById(todo.getTargetId());
        if (record != null && AcceptanceStatus.PENDING.name().equals(record.getStatus())) {
          record.setStatus(AcceptanceStatus.SUPERSEDED.name());
          record.setUpdateBy(actor);
          record.setUpdateTime(now);
          acceptanceRecordMapper.updateById(record);
        }
      }
      eventPublisher.publishEvent(
          TodoVoidedEvent.of(
              todo.getId(),
              todo.getKind(),
              teamId,
              todo.getTaskId(),
              todo.getActivationId(),
              todo.getTargetType(),
              todo.getTargetId(),
              "TASK_CANCELLED"));
    }
  }

  @Override
  @Transactional(rollbackFor = Exception.class)
  public void voidResourceRequest(String todoId, String grantId, String actor) {
    var todo = humanTodoMapper.selectById(todoId);
    if (todo == null
        || !"RESOURCE_GRANT".equals(todo.getTargetType())
        || !grantId.equals(todo.getTargetId())) return;
    String reason = "GRANT_REVOKED";
    if (humanTodoMapper.voidOpenById(todoId, reason, actor, LocalDateTime.now(BEIJING_ZONE)) == 1)
      eventPublisher.publishEvent(
          TodoVoidedEvent.of(
              todoId,
              todo.getKind(),
              todo.getTeamId(),
              todo.getTaskId(),
              todo.getActivationId(),
              todo.getTargetType(),
              grantId,
              reason));
  }

  /** {@inheritDoc} */
  @Override
  @Transactional(rollbackFor = Exception.class)
  public HumanTodoDto createTodo(CreateHumanTodoCommand command) {
    return createWithId(IdGenerator.nextId(), command);
  }

  @Override
  @Transactional(rollbackFor = Exception.class)
  public HumanTodoDto createPermissionTodo(String reservedId, CreateHumanTodoCommand command) {
    if (command == null
        || !"PERMISSION_APPROVAL".equals(command.kind())
        || !"PERMISSION_DECISION".equals(command.targetType()))
      throw new BizException(CommonErrorCode.COMMON_4000);
    return createWithId(TodoDomainRules.validateRequiredId(reservedId, "权限待办 ID"), command);
  }

  private HumanTodoDto createWithId(String id, CreateHumanTodoCommand command) {
    if (command == null) {
      throw new BizException(CommonErrorCode.COMMON_4000, "创建待办命令不能为空");
    }
    HumanTodoType kind = HumanTodoType.parse(command.kind());
    String title = TodoDomainRules.validateTitle(command.title());
    String teamId = TodoDomainRules.validateRequiredId(command.teamId(), "团队 ID");
    String assigneeUserId =
        TodoDomainRules.validateRequiredId(command.assigneeUserId(), "处理人用户 ID");
    String contentJson =
        (command.contentJson() == null || command.contentJson().isBlank())
            ? EMPTY_JSON_OBJECT
            : command.contentJson().trim();

    LocalDateTime now = LocalDateTime.now(BEIJING_ZONE);
    LocalDateTime dueAt =
        command.dueAt() != null
            ? command.dueAt()
            : now.plusHours(TodoDomainRules.DEFAULT_DUE_HOURS);
    String escalateToUserId = resolveEscalateTarget(command.escalateToUserId(), teamId);
    String operatorId = resolveOperatorId(command.operatorId(), command.requestedByMemberId());

    HumanTodoEntity entity = new HumanTodoEntity();
    entity.setId(id);
    entity.setKind(kind.name());
    entity.setTitle(title);
    entity.setContent(contentJson);
    entity.setTeamId(teamId);
    entity.setTeamSessionId(trimToNull(command.teamSessionId()));
    entity.setTaskId(trimToNull(command.taskId()));
    entity.setTargetType(trimToNull(command.targetType()));
    entity.setTargetId(trimToNull(command.targetId()));
    entity.setTargetVersion(command.targetVersion());
    entity.setRequestedByMemberId(trimToNull(command.requestedByMemberId()));
    entity.setActivationId(trimToNull(command.activationId()));
    entity.setAssigneeUserId(assigneeUserId);
    entity.setEscalateToUserId(escalateToUserId);
    entity.setDueAt(dueAt);
    entity.setStatus(HumanTodoStatus.OPEN.name());
    entity.setCardMessageId(trimToNull(command.cardMessageId()));
    entity.setVersion(INITIAL_VERSION);
    entity.setCreateBy(operatorId);
    entity.setCreateTime(now);
    entity.setUpdateBy(operatorId);
    entity.setUpdateTime(now);

    humanTodoMapper.insert(entity);

    String notifyCategory =
        (kind == HumanTodoType.GENERAL_APPROVAL || kind == HumanTodoType.PERMISSION_APPROVAL)
            ? NOTIFY_CATEGORY_APPROVAL
            : NOTIFY_CATEGORY_TODO;
    String notifyPriority =
        kind == HumanTodoType.PERMISSION_APPROVAL ? NOTIFY_PRIORITY_URGENT : NOTIFY_PRIORITY_HIGH;
    notificationFacade.sendNotification(
        new SendNotificationCommand(
            assigneeUserId,
            notifyCategory,
            NOTIFY_TYPE_TODO_ASSIGNED,
            notifyPriority,
            title,
            "您有一条新的待办事项等待处理：" + title,
            NOTIFY_REF_TYPE_TODO,
            entity.getId(),
            TODO_LINK_PREFIX + entity.getId()));

    eventPublisher.publishEvent(
        TodoCreatedEvent.of(
            entity.getId(),
            entity.getKind(),
            entity.getTitle(),
            entity.getTeamId(),
            entity.getTaskId(),
            entity.getActivationId(),
            entity.getAssigneeUserId(),
            entity.getDueAt()));

    return toTodoDto(entity, now);
  }

  /** {@inheritDoc} */
  @Override
  @Transactional(rollbackFor = Exception.class)
  public HumanTodoDto decideTodo(DecideTodoCommand command) {
    if (command == null) {
      throw new BizException(CommonErrorCode.COMMON_4000, "待办决定命令不能为空");
    }
    String todoId = TodoDomainRules.validateRequiredId(command.todoId(), "待办 ID");
    String decidedBy = TodoDomainRules.validateRequiredId(command.decidedBy(), "决定人用户 ID");
    TodoDecisionValue decisionValue = TodoDecisionValue.parse(command.decision());
    TodoDecidedVia via = TodoDecidedVia.parseOrDefault(command.via());
    String comment = trimToNull(command.comment());

    HumanTodoEntity todo = humanTodoMapper.selectById(todoId);
    if (todo == null) {
      throw new BizException(CommonErrorCode.COMMON_4040, "待办不存在");
    }

    verifyDeciderAuthority(todo, decidedBy);

    HumanTodoStatus currentStatus = HumanTodoStatus.parse(todo.getStatus());
    TodoDomainRules.validateCanDecide(currentStatus, todo.getDecision(), todo.getVoidReason());

    HumanTodoType todoType = HumanTodoType.parse(todo.getKind());
    TodoDomainRules.validateDecisionForType(todoType, decisionValue, comment);

    LocalDateTime now = LocalDateTime.now(BEIJING_ZONE);
    int affected =
        command.expectedVersion() != null
            ? humanTodoMapper.casDecideWithVersion(
                todoId,
                decidedBy,
                now,
                decisionValue.name(),
                comment,
                via.name(),
                command.expectedVersion())
            : humanTodoMapper.casDecide(
                todoId, decidedBy, now, decisionValue.name(), comment, via.name());

    if (affected == 0) {
      handleCasConflict(todoId, command.expectedVersion());
    }

    boolean rememberInSession = command.rememberInSession() || decisionValue.isAlwaysRule();
    String patternHint = trimToNull(command.patternHint());

    ApprovalDecisionEntity decisionRecord = new ApprovalDecisionEntity();
    decisionRecord.setId(IdGenerator.nextId());
    decisionRecord.setTodoId(todoId);
    decisionRecord.setTeamId(todo.getTeamId());
    decisionRecord.setTaskId(todo.getTaskId());
    decisionRecord.setTodoKind(todoType.name());
    decisionRecord.setDecision(decisionValue.name());
    decisionRecord.setComment(comment);
    decisionRecord.setDecidedBy(decidedBy);
    decisionRecord.setDecidedVia(via.name());
    decisionRecord.setDecidedAt(now);
    decisionRecord.setRememberInSession(rememberInSession);
    decisionRecord.setPatternHint(patternHint);
    decisionRecord.setTargetType(todo.getTargetType());
    decisionRecord.setTargetId(todo.getTargetId());
    decisionRecord.setCreateBy(decidedBy);
    decisionRecord.setCreateTime(now);
    decisionRecord.setUpdateBy(decidedBy);
    decisionRecord.setUpdateTime(now);
    approvalDecisionMapper.insert(decisionRecord);

    if (todoType == HumanTodoType.PERMISSION_APPROVAL && todo.getTargetId() != null) {
      agentFacade.recordHumanDecision(
          todo.getTargetId(), decisionValue.name(), rememberInSession, patternHint, decidedBy);
    } else if (todoType == HumanTodoType.TASK_ACCEPTANCE && todo.getTargetId() != null) {
      applyAcceptanceDecision(
          todo.getTargetId(),
          decisionValue == TodoDecisionValue.APPROVE,
          comment,
          trimToNull(command.reworkTarget()),
          decidedBy,
          now);
    }

    eventPublisher.publishEvent(
        TodoDecidedEvent.of(
            todoId,
            todoType.name(),
            todo.getTeamId(),
            todo.getTaskId(),
            todo.getActivationId(),
            todo.getTargetType(),
            todo.getTargetId(),
            decisionValue.name(),
            comment,
            decidedBy,
            via.name(),
            rememberInSession,
            patternHint));

    HumanTodoEntity refreshed = humanTodoMapper.selectById(todoId);
    if (refreshed != null) {
      return toTodoDto(refreshed, now);
    }
    todo.setStatus(HumanTodoStatus.DECIDED.name());
    todo.setDecision(decisionValue.name());
    todo.setDecisionComment(comment);
    todo.setDecidedBy(decidedBy);
    todo.setDecidedAt(now);
    todo.setDecidedVia(via.name());
    todo.setVersion((todo.getVersion() == null ? INITIAL_VERSION : todo.getVersion()) + 1);
    return toTodoDto(todo, now);
  }

  /** {@inheritDoc} */
  @Override
  @Transactional(rollbackFor = Exception.class)
  public int voidOpenTodosByActivation(String activationId, String reason) {
    String normalizedActivationId =
        TodoDomainRules.validateRequiredId(activationId, "Activation ID");
    String voidReason = TodoDomainRules.normalizeVoidReason(reason);
    LocalDateTime now = LocalDateTime.now(BEIJING_ZONE);

    LambdaQueryWrapper<HumanTodoEntity> query =
        new LambdaQueryWrapper<HumanTodoEntity>()
            .eq(HumanTodoEntity::getActivationId, normalizedActivationId)
            .eq(HumanTodoEntity::getStatus, HumanTodoStatus.OPEN.name());
    List<HumanTodoEntity> openTodos = humanTodoMapper.selectList(query);

    int updated =
        humanTodoMapper.voidOpenByActivation(normalizedActivationId, voidReason, SYSTEM_ACTOR, now);
    agentFacade.voidOpenDecisionsByActivation(normalizedActivationId);

    if (openTodos != null) {
      for (HumanTodoEntity todo : openTodos) {
        eventPublisher.publishEvent(
            TodoVoidedEvent.of(
                todo.getId(),
                todo.getKind(),
                todo.getTeamId(),
                todo.getTaskId(),
                normalizedActivationId,
                todo.getTargetType(),
                todo.getTargetId(),
                voidReason));
      }
    }
    return updated;
  }

  /** {@inheritDoc} */
  @Override
  @Transactional(rollbackFor = Exception.class)
  public int expireOverdueTodos() {
    LocalDateTime now = LocalDateTime.now(BEIJING_ZONE);
    LambdaQueryWrapper<HumanTodoEntity> query =
        new LambdaQueryWrapper<HumanTodoEntity>()
            .eq(HumanTodoEntity::getStatus, HumanTodoStatus.OPEN.name())
            .isNotNull(HumanTodoEntity::getDueAt)
            .le(HumanTodoEntity::getDueAt, now);
    List<HumanTodoEntity> overdueList = humanTodoMapper.selectList(query);
    if (overdueList == null || overdueList.isEmpty()) {
      return 0;
    }

    int expiredCount = 0;
    for (HumanTodoEntity todo : overdueList) {
      int updated = humanTodoMapper.casExpireAndEscalate(todo.getId(), now, SYSTEM_ACTOR);
      if (updated <= 0) {
        continue;
      }
      expiredCount++;
      if ("PERMISSION_APPROVAL".equals(todo.getKind()))
        eventPublisher.publishEvent(
            new com.cimi.teams.approval.api.PermissionExpired(
                todo.getActivationId(), todo.getId()));
      String escalateTarget = resolveEscalateTarget(todo.getEscalateToUserId(), todo.getTeamId());
      if (escalateTarget != null) {
        notificationFacade.sendNotification(
            new SendNotificationCommand(
                escalateTarget,
                NOTIFY_CATEGORY_TODO,
                NOTIFY_TYPE_TODO_OVERDUE_ESCALATED,
                NOTIFY_PRIORITY_URGENT,
                "待办逾期升级：" + todo.getTitle(),
                "原处理人未在截止时间前完成处理，系统已自动标记逾期并升级通知您关注。",
                NOTIFY_REF_TYPE_TODO,
                todo.getId(),
                TODO_LINK_PREFIX + todo.getId()));
      }
    }
    return expiredCount;
  }

  /** {@inheritDoc} */
  @Override
  @Transactional(rollbackFor = Exception.class)
  public AcceptanceRecordDto submitAcceptance(SubmitAcceptanceCommand command) {
    if (command == null) {
      throw new BizException(CommonErrorCode.COMMON_4000, "提交验收命令不能为空");
    }
    String teamId = TodoDomainRules.validateRequiredId(command.teamId(), "团队 ID");
    String taskId = TodoDomainRules.validateRequiredId(command.taskId(), "任务 ID");
    String submittedByMemberId =
        TodoDomainRules.validateRequiredId(command.submittedByMemberId(), "提交者成员 ID");
    String method = normalizeAcceptanceMethod(command.method());
    String purpose =
        (command.purpose() == null || command.purpose().isBlank())
            ? DEFAULT_ACCEPTANCE_PURPOSE
            : command.purpose().trim().toUpperCase(Locale.ROOT);
    List<String> artifactVersionIds = command.artifactVersionIds();
    String inputHash = TodoDomainRules.computeInputHash(artifactVersionIds);

    List<String> cleanVersionIds =
        artifactVersionIds.stream().map(String::trim).distinct().toList();
    if (cleanVersionIds.size() != artifactVersionIds.size())
      throw new BizException(CommonErrorCode.COMMON_4000, "验收清单不能包含重复版本");

    if (ACCEPTANCE_METHOD_MANUAL.equals(method)) {
      TodoDomainRules.validateRequiredId(command.acceptorUserId(), "人工验收人用户 ID");
    }

    LocalDateTime now = LocalDateTime.now(BEIJING_ZONE);
    String operatorId = resolveOperatorId(command.operatorId(), submittedByMemberId);

    acceptanceRecordMapper.lockSubmissions(taskId);
    boolean verification = VERIFICATION.equals(purpose);
    if (verification && !ACCEPTANCE_METHOD_MANUAL.equals(method))
      throw new BizException(CommonErrorCode.COMMON_4000, "独立验证需要明确的验收人");
    int requested = command.round() == null ? FIRST_ROUND : command.round();
    if (requested < 1) throw new BizException(CommonErrorCode.COMMON_4000, "轮次必须为正数");
    if (verification || command.round() != null) {
      var prior =
          acceptanceRecordMapper.selectOne(
              new LambdaQueryWrapper<AcceptanceRecordEntity>()
                  .eq(AcceptanceRecordEntity::getTaskId, taskId)
                  .eq(AcceptanceRecordEntity::getInputHash, inputHash)
                  .eq(AcceptanceRecordEntity::getPurpose, purpose)
                  .eq(AcceptanceRecordEntity::getRound, requested));
      if (prior != null) {
        if (!teamId.equals(prior.getTeamId()) || !method.equals(prior.getMethod()))
          throw new BizException(CommonErrorCode.COMMON_4090, "验收参数不匹配");
        return toAcceptanceDto(prior, readStringListJson(prior.getArtifactVersionIds()));
      }
    }
    for (String id : cleanVersionIds) {
      var version =
          workspaceFacade
              .getArtifactVersion(id)
              .orElseThrow(
                  () -> new BizException(CommonErrorCode.COMMON_4040, "绑定的产物版本不存在: " + id));
      if (TASK_DELIVERY.equals(purpose) && !"PUBLISHED".equals(version.status()))
        throw new BizException(CommonErrorCode.COMMON_4090, "请提交尚未验收的新版本");
    }
    if (!verification) {
      var pending =
          acceptanceRecordMapper.selectList(
              new LambdaQueryWrapper<AcceptanceRecordEntity>()
                  .eq(AcceptanceRecordEntity::getTaskId, taskId)
                  .eq(AcceptanceRecordEntity::getStatus, AcceptanceStatus.PENDING.name())
                  .notIn(AcceptanceRecordEntity::getPurpose, purpose, VERIFICATION));
      for (var record : pending) {
        if ((TASK_DELIVERY.equals(purpose) || TASK_DELIVERY.equals(record.getPurpose()))
            && !Collections.disjoint(
                readStringListJson(record.getArtifactVersionIds()), cleanVersionIds))
          throw new BizException(CommonErrorCode.COMMON_4090, "该版本已在其他验收清单中");
      }
    }
    int nextRound =
        verification
            ? requested
            : supersedePendingRecordsAndResolveRound(
                taskId, purpose, command.round(), operatorId, now);

    AcceptanceRecordEntity record = new AcceptanceRecordEntity();
    record.setId(IdGenerator.nextId());
    record.setTeamId(teamId);
    record.setTaskId(taskId);
    record.setRound(nextRound);
    record.setPurpose(purpose);
    record.setMethod(method);
    record.setArtifactVersionId(cleanVersionIds.get(0));
    record.setArtifactVersionIds(writeStringListJson(cleanVersionIds));
    record.setInputHash(inputHash);
    record.setSubmittedByMemberId(submittedByMemberId);
    record.setSubmitNote(trimToNull(command.submitNote()));
    record.setVersion(INITIAL_VERSION);
    record.setCreateBy(operatorId);
    record.setCreateTime(now);
    record.setUpdateBy(operatorId);
    record.setUpdateTime(now);

    if (ACCEPTANCE_METHOD_SELF.equals(method)) {
      record.setStatus(AcceptanceStatus.PASSED.name());
      record.setDecidedBy(operatorId);
      record.setDecidedAt(now);
      acceptanceRecordMapper.insert(record);
      for (String versionId : cleanVersionIds) {
        workspaceFacade.markArtifactVersionAcceptance(versionId, true, operatorId);
      }
      return toAcceptanceDto(record, cleanVersionIds);
    }

    record.setStatus(AcceptanceStatus.PENDING.name());
    acceptanceRecordMapper.insert(record);

    String todoTitle =
        (command.taskTitle() != null && !command.taskTitle().isBlank())
            ? "人工验收：" + command.taskTitle().trim() + "（第 " + nextRound + " 轮）"
            : "任务成果人工验收（第 " + nextRound + " 轮）";
    String todoContent =
        buildAcceptanceContentJson(record.getId(), cleanVersionIds, record.getSubmitNote());
    HumanTodoDto createdTodo =
        createTodo(
            new CreateHumanTodoCommand(
                HumanTodoType.TASK_ACCEPTANCE.name(),
                todoTitle,
                todoContent,
                teamId,
                command.teamSessionId(),
                taskId,
                TARGET_TYPE_ACCEPTANCE_RECORD,
                record.getId(),
                record.getVersion(),
                submittedByMemberId,
                null,
                command.acceptorUserId().trim(),
                command.escalateToUserId(),
                command.dueAt(),
                null,
                operatorId));

    record.setTodoId(createdTodo.id());
    acceptanceRecordMapper.updateById(record);
    if (verification)
      eventPublisher.publishEvent(new VerificationRequested(record.getId(), taskId, teamId));

    return toAcceptanceDto(record, cleanVersionIds);
  }

  @Override
  public Optional<AcceptanceRecordDto> findPendingVerification(String teamId, String id) {
    return Optional.ofNullable(acceptanceRecordMapper.selectById(id))
        .filter(
            r ->
                teamId.equals(r.getTeamId())
                    && VERIFICATION.equals(r.getPurpose())
                    && AcceptanceStatus.PENDING.name().equals(r.getStatus()))
        .map(r -> toAcceptanceDto(r, readStringListJson(r.getArtifactVersionIds())));
  }

  /** {@inheritDoc} */
  @Override
  @Transactional(readOnly = true)
  public CursorPageResponse<HumanTodoDto> listMyTodos(
      String userId,
      String status,
      String kind,
      String teamId,
      Boolean overdue,
      String cursor,
      Integer limit) {
    String normalizedUserId = TodoDomainRules.validateRequiredId(userId, "用户 ID");
    int effectiveLimit = TodoDomainRules.normalizeLimit(limit);
    LocalDateTime now = LocalDateTime.now(BEIJING_ZONE);

    LambdaQueryWrapper<HumanTodoEntity> wrapper =
        new LambdaQueryWrapper<HumanTodoEntity>()
            .eq(HumanTodoEntity::getAssigneeUserId, normalizedUserId);

    if (status != null && !status.isBlank()) {
      HumanTodoStatus parsedStatus = HumanTodoStatus.parse(status);
      wrapper.eq(HumanTodoEntity::getStatus, parsedStatus.name());
    }
    if (kind != null && !kind.isBlank()) {
      HumanTodoType parsedKind = HumanTodoType.parse(kind);
      wrapper.eq(HumanTodoEntity::getKind, parsedKind.name());
    }
    if (teamId != null && !teamId.isBlank()) {
      wrapper.eq(HumanTodoEntity::getTeamId, teamId.trim());
    }
    if (Boolean.TRUE.equals(overdue)) {
      wrapper
          .eq(HumanTodoEntity::getStatus, HumanTodoStatus.OPEN.name())
          .isNotNull(HumanTodoEntity::getDueAt)
          .le(HumanTodoEntity::getDueAt, now);
    }
    if (cursor != null && !cursor.isBlank()) {
      TodoDomainRules.CursorToken token = TodoDomainRules.decodeCursor(cursor);
      wrapper.and(
          w ->
              w.lt(HumanTodoEntity::getCreateTime, token.createTime())
                  .or(
                      tie ->
                          tie.eq(HumanTodoEntity::getCreateTime, token.createTime())
                              .lt(HumanTodoEntity::getId, token.id())));
    }

    wrapper
        .orderByDesc(HumanTodoEntity::getCreateTime)
        .orderByDesc(HumanTodoEntity::getId)
        .last("LIMIT " + (effectiveLimit + 1));

    List<HumanTodoEntity> rows = humanTodoMapper.selectList(wrapper);
    if (rows == null || rows.isEmpty()) {
      return CursorPageResponse.empty();
    }

    boolean hasMore = rows.size() > effectiveLimit;
    List<HumanTodoEntity> pageRows = hasMore ? rows.subList(0, effectiveLimit) : rows;
    List<HumanTodoDto> items = pageRows.stream().map(e -> toTodoDto(e, now)).toList();

    String nextCursor = null;
    if (hasMore) {
      HumanTodoEntity last = pageRows.get(pageRows.size() - 1);
      if (last.getCreateTime() != null && last.getId() != null) {
        nextCursor = TodoDomainRules.encodeCursor(last.getCreateTime(), last.getId());
      }
    }
    return CursorPageResponse.of(items, nextCursor, hasMore);
  }

  /** {@inheritDoc} */
  @Override
  @Transactional(propagation = org.springframework.transaction.annotation.Propagation.MANDATORY)
  public HumanTodoDto lockPermissionForSuspend(String activationId) {
    var todos = humanTodoMapper.lockPermissions(activationId);
    if (todos.size() != 1 || "VOIDED".equals(todos.get(0).getStatus()))
      throw new BizException(CommonErrorCode.COMMON_4090, "挂起需要唯一有效的工具审批");
    return toTodoDto(todos.get(0), LocalDateTime.now(BEIJING_ZONE));
  }

  @Override
  @Transactional(readOnly = true)
  public Optional<HumanTodoDto> findTodoById(String todoId) {
    String normalizedId = TodoDomainRules.validateRequiredId(todoId, "待办 ID");
    HumanTodoEntity entity = humanTodoMapper.selectById(normalizedId);
    if (entity == null) {
      return Optional.empty();
    }
    return Optional.of(toTodoDto(entity, LocalDateTime.now(BEIJING_ZONE)));
  }

  /** {@inheritDoc} */
  @Override
  @Transactional(readOnly = true)
  public TodoSummaryDto getMyTodoSummary(String userId) {
    String normalizedUserId = TodoDomainRules.validateRequiredId(userId, "用户 ID");
    LocalDateTime now = LocalDateTime.now(BEIJING_ZONE);
    LambdaQueryWrapper<HumanTodoEntity> wrapper =
        new LambdaQueryWrapper<HumanTodoEntity>()
            .eq(HumanTodoEntity::getAssigneeUserId, normalizedUserId)
            .eq(HumanTodoEntity::getStatus, HumanTodoStatus.OPEN.name());
    List<HumanTodoEntity> openTodos = humanTodoMapper.selectList(wrapper);
    if (openTodos == null || openTodos.isEmpty()) {
      return new TodoSummaryDto(0L, 0L, Collections.emptyMap());
    }
    long overdueCount = 0L;
    Map<String, Long> byKind = new LinkedHashMap<>();
    for (HumanTodoEntity todo : openTodos) {
      byKind.merge(todo.getKind(), 1L, Long::sum);
      if (TodoDomainRules.isOverdue(todo.getDueAt(), HumanTodoStatus.OPEN, now)) {
        overdueCount++;
      }
    }
    return new TodoSummaryDto(openTodos.size(), overdueCount, Collections.unmodifiableMap(byKind));
  }

  /** {@inheritDoc} */
  @Override
  @Transactional(rollbackFor = Exception.class)
  public HumanTodoDto markTodoRead(String userId, String todoId) {
    String normalizedUserId = TodoDomainRules.validateRequiredId(userId, "用户 ID");
    String normalizedTodoId = TodoDomainRules.validateRequiredId(todoId, "待办 ID");
    HumanTodoEntity entity = humanTodoMapper.selectById(normalizedTodoId);
    if (entity == null) {
      throw new BizException(CommonErrorCode.COMMON_4040, "待办不存在");
    }
    if (!normalizedUserId.equals(entity.getAssigneeUserId())) {
      throw new BizException(CommonErrorCode.COMMON_4030, "无权操作他人待办");
    }
    LocalDateTime now = LocalDateTime.now(BEIJING_ZONE);
    if (entity.getReadAt() == null) {
      entity.setReadAt(now);
      entity.setUpdateBy(normalizedUserId);
      entity.setUpdateTime(now);
      if (humanTodoMapper.markRead(normalizedTodoId, normalizedUserId, now) != 1)
        throw new BizException(CommonErrorCode.COMMON_4090, "处理人已变更");
    }
    return toTodoDto(entity, now);
  }

  /** {@inheritDoc} */
  @Override
  @Transactional(readOnly = true)
  public List<AcceptanceRecordDto> listAcceptanceRecords(String taskId) {
    String normalizedTaskId = TodoDomainRules.validateRequiredId(taskId, "任务 ID");
    LambdaQueryWrapper<AcceptanceRecordEntity> wrapper =
        new LambdaQueryWrapper<AcceptanceRecordEntity>()
            .eq(AcceptanceRecordEntity::getTaskId, normalizedTaskId)
            .orderByDesc(AcceptanceRecordEntity::getRound)
            .orderByDesc(AcceptanceRecordEntity::getCreateTime);
    List<AcceptanceRecordEntity> rows = acceptanceRecordMapper.selectList(wrapper);
    if (rows == null || rows.isEmpty()) {
      return Collections.emptyList();
    }
    return rows.stream()
        .map(r -> toAcceptanceDto(r, readStringListJson(r.getArtifactVersionIds())))
        .toList();
  }

  private void verifyDeciderAuthority(HumanTodoEntity todo, String decidedBy) {
    boolean isAssignee = decidedBy.equals(todo.getAssigneeUserId());
    boolean isEscalatee =
        todo.getEscalateToUserId() != null && decidedBy.equals(todo.getEscalateToUserId());
    if (!isAssignee && !isEscalatee) {
      throw new BizException(CommonErrorCode.COMMON_4030, "仅指定处理人或升级人可处理该待办");
    }
  }

  private void handleCasConflict(String todoId, Integer expectedVersion) {
    HumanTodoEntity latest = humanTodoMapper.selectById(todoId);
    if (latest == null) {
      throw new BizException(CommonErrorCode.COMMON_4040, "待办不存在");
    }
    HumanTodoStatus latestStatus = HumanTodoStatus.parse(latest.getStatus());
    TodoDomainRules.validateCanDecide(latestStatus, latest.getDecision(), latest.getVoidReason());
    if (expectedVersion != null && !expectedVersion.equals(latest.getVersion())) {
      throw new BizException(
          CommonErrorCode.COMMON_4090,
          "待办版本已变化，请刷新后重试",
          Map.of("currentVersion", latest.getVersion()));
    }
    throw new BizException(
        TeamsErrorCode.TODO_4091, "待办已被其他入口并发处理，请刷新最新状态", Map.of("status", latest.getStatus()));
  }

  private void applyAcceptanceDecision(
      String acceptanceRecordId,
      boolean approved,
      String comment,
      String reworkTarget,
      String decidedBy,
      LocalDateTime now) {
    AcceptanceRecordEntity record = acceptanceRecordMapper.selectById(acceptanceRecordId);
    if (record == null) {
      throw new BizException(CommonErrorCode.COMMON_4040, "关联验收记录不存在");
    }
    record.setStatus(approved ? AcceptanceStatus.PASSED.name() : AcceptanceStatus.REJECTED.name());
    record.setReason(comment);
    record.setReworkTarget(reworkTarget);
    record.setDecidedBy(decidedBy);
    record.setDecidedAt(now);
    record.setUpdateBy(decidedBy);
    record.setUpdateTime(now);
    acceptanceRecordMapper.updateById(record);

    if (VERIFICATION.equals(record.getPurpose())) return;
    List<String> versionIds = readStringListJson(record.getArtifactVersionIds());
    if (versionIds.isEmpty() && record.getArtifactVersionId() != null) {
      versionIds = List.of(record.getArtifactVersionId());
    }
    for (String versionId : versionIds) {
      workspaceFacade.markArtifactVersionAcceptance(versionId, approved, decidedBy);
    }
  }

  private int supersedePendingRecordsAndResolveRound(
      String taskId, String purpose, Integer requestedRound, String operatorId, LocalDateTime now) {
    LambdaQueryWrapper<AcceptanceRecordEntity> query =
        new LambdaQueryWrapper<AcceptanceRecordEntity>()
            .eq(AcceptanceRecordEntity::getTaskId, taskId)
            .eq(AcceptanceRecordEntity::getPurpose, purpose)
            .orderByDesc(AcceptanceRecordEntity::getRound);
    List<AcceptanceRecordEntity> existing = acceptanceRecordMapper.selectList(query);
    int maxRound = 0;
    if (existing != null) {
      for (AcceptanceRecordEntity item : existing) {
        if (item.getRound() != null && item.getRound() > maxRound) {
          maxRound = item.getRound();
        }
        if (AcceptanceStatus.PENDING.name().equals(item.getStatus())) {
          item.setStatus(AcceptanceStatus.SUPERSEDED.name());
          item.setUpdateBy(operatorId);
          item.setUpdateTime(now);
          acceptanceRecordMapper.updateById(item);
          if (item.getTodoId() != null && !item.getTodoId().isBlank()) {
            humanTodoMapper.voidOpenById(
                item.getTodoId(), TodoDomainRules.VOID_REASON_VERSION_SUPERSEDED, operatorId, now);
          }
        }
      }
    }
    if (requestedRound != null && requestedRound > 0) {
      return requestedRound;
    }
    return maxRound == 0 ? FIRST_ROUND : maxRound + 1;
  }

  private String resolveEscalateTarget(String explicitEscalateTo, String teamId) {
    if (explicitEscalateTo != null && !explicitEscalateTo.isBlank()) {
      return explicitEscalateTo.trim();
    }
    Optional<TeamSummaryDto> team = orgFacade.findTeamById(teamId);
    return team.map(TeamSummaryDto::ownerUserId).filter(id -> !id.isBlank()).orElse(null);
  }

  private static String resolveOperatorId(String explicitOperator, String fallbackMemberId) {
    if (explicitOperator != null && !explicitOperator.isBlank()) {
      return explicitOperator.trim();
    }
    if (fallbackMemberId != null && !fallbackMemberId.isBlank()) {
      return fallbackMemberId.trim();
    }
    return SYSTEM_ACTOR;
  }

  private static String normalizeAcceptanceMethod(String rawMethod) {
    if (rawMethod == null || rawMethod.isBlank()) {
      return ACCEPTANCE_METHOD_MANUAL;
    }
    String normalized = rawMethod.trim().toUpperCase(Locale.ROOT);
    if (!ACCEPTANCE_METHOD_MANUAL.equals(normalized)
        && !ACCEPTANCE_METHOD_SELF.equals(normalized)) {
      throw new BizException(CommonErrorCode.COMMON_4000, "不支持的验收方式: " + rawMethod);
    }
    return normalized;
  }

  private String writeStringListJson(List<String> values) {
    try {
      return objectMapper.writeValueAsString(values);
    } catch (JacksonException ex) {
      throw new BizException(CommonErrorCode.COMMON_5000, "序列化产物版本列表失败");
    }
  }

  private List<String> readStringListJson(String json) {
    if (json == null || json.isBlank()) {
      return Collections.emptyList();
    }
    try {
      List<String> parsed = objectMapper.readValue(json, STRING_LIST_TYPE);
      return parsed == null ? Collections.emptyList() : parsed;
    } catch (JacksonException ex) {
      throw new BizException(CommonErrorCode.COMMON_5000, "解析产物版本列表失败");
    }
  }

  private String buildAcceptanceContentJson(
      String acceptanceRecordId, List<String> artifactVersionIds, String submitNote) {
    Map<String, Object> payload = new LinkedHashMap<>();
    payload.put("acceptanceRecordId", acceptanceRecordId);
    payload.put("artifactVersionIds", artifactVersionIds);
    if (submitNote != null) {
      payload.put("submitNote", submitNote);
    }
    try {
      return objectMapper.writeValueAsString(payload);
    } catch (JacksonException ex) {
      throw new BizException(CommonErrorCode.COMMON_5000, "构建验收待办内容失败");
    }
  }

  private static String trimToNull(String value) {
    if (value == null || value.isBlank()) {
      return null;
    }
    return value.trim();
  }

  private static HumanTodoDto toTodoDto(HumanTodoEntity entity, LocalDateTime now) {
    HumanTodoStatus status = HumanTodoStatus.parse(entity.getStatus());
    return new HumanTodoDto(
        entity.getId(),
        entity.getKind(),
        entity.getTitle(),
        entity.getContent(),
        entity.getTeamId(),
        entity.getTeamSessionId(),
        entity.getTaskId(),
        entity.getTargetType(),
        entity.getTargetId(),
        entity.getTargetVersion(),
        entity.getRequestedByMemberId(),
        entity.getActivationId(),
        entity.getAssigneeUserId(),
        entity.getEscalateToUserId(),
        entity.getDueAt(),
        TodoDomainRules.isOverdue(entity.getDueAt(), status, now),
        entity.getEscalatedAt(),
        entity.getStatus(),
        entity.getDecision(),
        entity.getDecisionComment(),
        entity.getDecidedBy(),
        entity.getDecidedAt(),
        entity.getDecidedVia(),
        entity.getVoidReason(),
        entity.getCardMessageId(),
        entity.getReadAt(),
        entity.getVersion(),
        entity.getCreateTime());
  }

  private static AcceptanceRecordDto toAcceptanceDto(
      AcceptanceRecordEntity entity, List<String> artifactVersionIds) {
    return new AcceptanceRecordDto(
        entity.getId(),
        entity.getTeamId(),
        entity.getTaskId(),
        entity.getRound() == null ? FIRST_ROUND : entity.getRound(),
        entity.getPurpose(),
        entity.getMethod(),
        entity.getArtifactVersionId(),
        artifactVersionIds,
        entity.getInputHash(),
        entity.getSubmittedByMemberId(),
        entity.getSubmitNote(),
        entity.getStatus(),
        entity.getReason(),
        entity.getReworkTarget(),
        entity.getDecidedBy(),
        entity.getDecidedAt(),
        entity.getTodoId(),
        entity.getVersion(),
        entity.getCreateTime());
  }

  @Override
  public long pendingPermissions(List<String> activations) {
    return activations.isEmpty() ? 0 : humanTodoMapper.pendingPermissions(activations);
  }
}
