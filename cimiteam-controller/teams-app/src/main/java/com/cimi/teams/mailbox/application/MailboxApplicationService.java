package com.cimi.teams.mailbox.application;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.cimi.teams.agent.api.AgentFacade;
import com.cimi.teams.agent.api.AgentProfileDto;
import com.cimi.teams.agent.api.EvaluatePermissionCommand;
import com.cimi.teams.agent.api.PermissionDecisionDto;
import com.cimi.teams.approval.api.ApprovalFacade;
import com.cimi.teams.approval.api.CreateHumanTodoCommand;
import com.cimi.teams.approval.api.HumanTodoDto;
import com.cimi.teams.approval.api.TodoDecidedEvent;
import com.cimi.teams.budget.api.BudgetFacade;
import com.cimi.teams.budget.api.RecordUsageCommand;
import com.cimi.teams.context.api.ContextFacade;
import com.cimi.teams.context.api.ContextSummaryDto;
import com.cimi.teams.definition.api.CollabDefinitionDto;
import com.cimi.teams.definition.api.DefinitionFacade;
import com.cimi.teams.definition.api.GuardPolicyDto;
import com.cimi.teams.im.api.ImFacade;
import com.cimi.teams.im.api.MessageDto;
import com.cimi.teams.im.api.MessagePageDto;
import com.cimi.teams.im.api.MessageRecalledEvent;
import com.cimi.teams.im.api.ParticipationMode;
import com.cimi.teams.im.api.SendMessageCommand;
import com.cimi.teams.im.api.StreamFrameCommand;
import com.cimi.teams.im.api.StreamSnapshotDto;
import com.cimi.teams.mailbox.api.AckBatchResultDto;
import com.cimi.teams.mailbox.api.ActivationContextDto;
import com.cimi.teams.mailbox.api.ActivationDetailDto;
import com.cimi.teams.mailbox.api.ActivationDto;
import com.cimi.teams.mailbox.api.ClaimBatchResultDto;
import com.cimi.teams.mailbox.api.CompleteTurnCommand;
import com.cimi.teams.mailbox.api.CompleteTurnResultDto;
import com.cimi.teams.mailbox.api.ControlCommandDto;
import com.cimi.teams.mailbox.api.EnqueueMailboxItemCommand;
import com.cimi.teams.mailbox.api.IssuedMcpEndpointDto;
import com.cimi.teams.mailbox.api.ItemAckCommand;
import com.cimi.teams.mailbox.api.MailboxFacade;
import com.cimi.teams.mailbox.api.MailboxItemDto;
import com.cimi.teams.mailbox.api.McpActiveActivationDto;
import com.cimi.teams.mailbox.api.PermissionDecisionQueryResultDto;
import com.cimi.teams.mailbox.api.PermissionRequestCommand;
import com.cimi.teams.mailbox.api.PermissionRequestResultDto;
import com.cimi.teams.mailbox.api.ReportAliveResultDto;
import com.cimi.teams.mailbox.domain.ActivationStatus;
import com.cimi.teams.mailbox.domain.MailboxDomainRules;
import com.cimi.teams.mailbox.domain.MailboxItemStatus;
import com.cimi.teams.mailbox.domain.ParticipationPolicy;
import com.cimi.teams.mailbox.domain.YieldKind;
import com.cimi.teams.mailbox.infrastructure.ActivationEntity;
import com.cimi.teams.mailbox.infrastructure.ActivationItemEntity;
import com.cimi.teams.mailbox.infrastructure.ActivationItemMapper;
import com.cimi.teams.mailbox.infrastructure.ActivationMapper;
import com.cimi.teams.mailbox.infrastructure.MailboxItemEntity;
import com.cimi.teams.mailbox.infrastructure.MailboxItemMapper;
import com.cimi.teams.mailbox.infrastructure.MailboxLeaseEntity;
import com.cimi.teams.mailbox.infrastructure.MailboxLeaseMapper;
import com.cimi.teams.mailbox.infrastructure.WorkerControlBus;
import com.cimi.teams.org.api.OrgFacade;
import com.cimi.teams.org.api.TeamMemberDto;
import com.cimi.teams.org.api.TeamMemberPausedEvent;
import com.cimi.teams.org.api.TeamSummaryDto;
import com.cimi.teams.platform.core.error.BizException;
import com.cimi.teams.platform.core.error.CommonErrorCode;
import com.cimi.teams.platform.core.error.TeamsErrorCode;
import com.cimi.teams.platform.core.id.IdGenerator;
import com.cimi.teams.platform.data.handler.AuditMetaObjectHandler;
import com.cimi.teams.platform.messaging.envelope.EventEnvelope;
import com.cimi.teams.platform.messaging.outbox.OutboxService;
import com.cimi.teams.router.api.RoundtableTurnClosed;
import com.cimi.teams.router.api.RouteDecidedEvent;
import com.cimi.teams.session.api.IssuedMcpCredentialDto;
import com.cimi.teams.session.api.McpCredentialPrincipalDto;
import com.cimi.teams.session.api.MemberSessionDto;
import com.cimi.teams.session.api.SessionFacade;
import com.cimi.teams.session.api.TeamSessionDto;
import com.cimi.teams.task.api.TaskAssignedEvent;
import com.cimi.teams.task.api.TaskCancelledEvent;
import com.cimi.teams.task.api.TaskDto;
import com.cimi.teams.task.api.TaskFacade;
import com.cimi.teams.task.api.TaskPausedEvent;
import com.cimi.teams.workspace.api.WorkspaceDto;
import com.cimi.teams.workspace.api.WorkspaceFacade;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Mailbox 与 Activation 核心应用编排服务（实现 {@link MailboxFacade}）。
 *
 * <p>完整落地一期核心执行规约：R6 流式草稿与终止映射、R7 CompleteTurn 非终态 CAS 幂等与活跃耗时记账、R16 防抖入队/空批次不占租约/并发受限
 * MB_4291/唤醒扫描、R17 控制命令路由与权限补查、R18 统一 fencing 校验、R19 {@code consumed_seq} 推进、R20 {@code
 * ReportAlive} 对账、R21 终态作废未决审批与决策、R22 团队并发校验豁免审批等待、R23 执行详情组装、R24 MCP 换主作废与持有者校验、R25 {@code
 * chain_depth} 聚合与传播、R27 级联取消。
 */
@Service
public class MailboxApplicationService implements MailboxFacade {

  private static final Logger log = LoggerFactory.getLogger(MailboxApplicationService.class);

  /** Kafka 唤醒主题名。 */
  public static final String TOPIC_MAILBOX = "teams.mailbox";

  /** Outbox 事件类型：有待办可领。 */
  public static final String EVENT_MAILBOX_READY = "mailbox.ready";

  /** 控制命令类型常量。 */
  public static final String CMD_CANCEL_ACTIVATION = "CANCEL_ACTIVATION";

  public static final String CMD_PERMISSION_DECIDED = "PERMISSION_DECIDED";

  /** 默认租约时长（60 秒）。 */
  public static final Duration DEFAULT_LEASE_TTL = Duration.ofSeconds(60);

  /** 普通消息防抖默认窗口（800 毫秒）。 */
  public static final long DEFAULT_DEBOUNCE_MS = 800L;

  /** 默认团队最大并发 Activation 数。 */
  public static final int DEFAULT_MAX_TEAM_CONCURRENCY = 5;

  /** 默认 MCP 凭证有效期（2 小时）。 */
  public static final Duration DEFAULT_MCP_CREDENTIAL_TTL = Duration.ofHours(2);

  /** 权限待办默认超时（30 分钟）。 */
  public static final Duration DEFAULT_PERMISSION_TODO_TTL = Duration.ofMinutes(30);

  private static final int DEFAULT_LIST_LIMIT = 50;
  private static final int MAX_LIST_LIMIT = 200;
  private static final int DEFAULT_DELTA_MESSAGE_LIMIT = 100;
  private static final String DEFAULT_MCP_URL = "http://localhost:8080/mcp";
  private final WorkspaceDispatch dispatch;
  private final VerificationDispatch verificationDispatch;
  private final MailboxItemMapper mailboxItemMapper;
  private final MailboxLeaseMapper mailboxLeaseMapper;
  private final ActivationMapper activationMapper;
  private final ActivationItemMapper activationItemMapper;
  private final WorkerControlBus workerControlBus;
  private final OutboxService outboxService;
  private final SessionFacade sessionFacade;
  private final ImFacade imFacade;
  private final ApprovalFacade approvalFacade;
  private final AgentFacade agentFacade;
  private final BudgetFacade budgetFacade;
  private final OrgFacade orgFacade;
  private final DefinitionFacade definitionFacade;
  private final TaskFacade taskFacade;
  private final ContextFacade contextFacade;
  private final WorkspaceFacade workspaceFacade;
  private final Clock clock;
  private final long debounceMs;
  private final Duration leaseTtl;
  private final int defaultMaxTeamConcurrency;
  private final String mcpServerUrl;

  /** 协作会话到团队 ID 的轻量缓存（用于跨模块无表 JOIN 场景下快速定位 teamId）。 */
  private final Map<String, String> teamSessionToTeamCache = new ConcurrentHashMap<>();

  /** Spring 自动装配构造器。 */
  @Autowired
  public MailboxApplicationService(
      WorkspaceDispatch dispatch,
      VerificationDispatch verificationDispatch,
      MailboxItemMapper mailboxItemMapper,
      MailboxLeaseMapper mailboxLeaseMapper,
      ActivationMapper activationMapper,
      ActivationItemMapper activationItemMapper,
      WorkerControlBus workerControlBus,
      OutboxService outboxService,
      SessionFacade sessionFacade,
      ImFacade imFacade,
      ApprovalFacade approvalFacade,
      AgentFacade agentFacade,
      BudgetFacade budgetFacade,
      OrgFacade orgFacade,
      DefinitionFacade definitionFacade,
      TaskFacade taskFacade,
      ContextFacade contextFacade,
      WorkspaceFacade workspaceFacade,
      @Value("${teams.mailbox.debounce-ms:800}") long debounceMs,
      @Value("${teams.mailbox.lease-ttl-seconds:60}") long leaseTtlSeconds,
      @Value("${teams.mailbox.max-team-concurrency:5}") int defaultMaxTeamConcurrency,
      @Value("${teams.mcp.server-url:http://localhost:8080/mcp}") String mcpServerUrl) {
    this(
        dispatch,
        verificationDispatch,
        mailboxItemMapper,
        mailboxLeaseMapper,
        activationMapper,
        activationItemMapper,
        workerControlBus,
        outboxService,
        sessionFacade,
        imFacade,
        approvalFacade,
        agentFacade,
        budgetFacade,
        orgFacade,
        definitionFacade,
        taskFacade,
        contextFacade,
        workspaceFacade,
        Clock.system(AuditMetaObjectHandler.BEIJING_ZONE),
        debounceMs,
        Duration.ofSeconds(leaseTtlSeconds > 0 ? leaseTtlSeconds : 60),
        defaultMaxTeamConcurrency > 0 ? defaultMaxTeamConcurrency : DEFAULT_MAX_TEAM_CONCURRENCY,
        mcpServerUrl);
  }

  /** 完整构造器（便于单元测试注入可控 {@link Clock}）。 */
  public MailboxApplicationService(
      WorkspaceDispatch dispatch,
      VerificationDispatch verificationDispatch,
      MailboxItemMapper mailboxItemMapper,
      MailboxLeaseMapper mailboxLeaseMapper,
      ActivationMapper activationMapper,
      ActivationItemMapper activationItemMapper,
      WorkerControlBus workerControlBus,
      OutboxService outboxService,
      SessionFacade sessionFacade,
      ImFacade imFacade,
      ApprovalFacade approvalFacade,
      AgentFacade agentFacade,
      BudgetFacade budgetFacade,
      OrgFacade orgFacade,
      DefinitionFacade definitionFacade,
      TaskFacade taskFacade,
      ContextFacade contextFacade,
      WorkspaceFacade workspaceFacade,
      Clock clock,
      long debounceMs,
      Duration leaseTtl,
      int defaultMaxTeamConcurrency,
      String mcpServerUrl) {
    this.dispatch = dispatch;
    this.verificationDispatch = verificationDispatch;
    this.mailboxItemMapper = Objects.requireNonNull(mailboxItemMapper, "mailboxItemMapper");
    this.mailboxLeaseMapper = Objects.requireNonNull(mailboxLeaseMapper, "mailboxLeaseMapper");
    this.activationMapper = Objects.requireNonNull(activationMapper, "activationMapper");
    this.activationItemMapper =
        Objects.requireNonNull(activationItemMapper, "activationItemMapper");
    this.workerControlBus = Objects.requireNonNull(workerControlBus, "workerControlBus");
    this.outboxService = Objects.requireNonNull(outboxService, "outboxService");
    this.sessionFacade = Objects.requireNonNull(sessionFacade, "sessionFacade");
    this.imFacade = Objects.requireNonNull(imFacade, "imFacade");
    this.approvalFacade = Objects.requireNonNull(approvalFacade, "approvalFacade");
    this.agentFacade = Objects.requireNonNull(agentFacade, "agentFacade");
    this.budgetFacade = Objects.requireNonNull(budgetFacade, "budgetFacade");
    this.orgFacade = Objects.requireNonNull(orgFacade, "orgFacade");
    this.definitionFacade = Objects.requireNonNull(definitionFacade, "definitionFacade");
    this.taskFacade = Objects.requireNonNull(taskFacade, "taskFacade");
    this.contextFacade = Objects.requireNonNull(contextFacade, "contextFacade");
    this.workspaceFacade = Objects.requireNonNull(workspaceFacade, "workspaceFacade");
    this.clock = clock != null ? clock : Clock.system(AuditMetaObjectHandler.BEIJING_ZONE);
    this.debounceMs = Math.max(debounceMs, 0L);
    this.leaseTtl = leaseTtl != null ? leaseTtl : DEFAULT_LEASE_TTL;
    this.defaultMaxTeamConcurrency =
        defaultMaxTeamConcurrency > 0 ? defaultMaxTeamConcurrency : DEFAULT_MAX_TEAM_CONCURRENCY;
    this.mcpServerUrl =
        (mcpServerUrl == null || mcpServerUrl.isBlank()) ? DEFAULT_MCP_URL : mcpServerUrl;
  }

  // ============================================================================
  // 领域事件监听
  // ============================================================================

  @org.springframework.transaction.event.TransactionalEventListener
  @Transactional(propagation = org.springframework.transaction.annotation.Propagation.REQUIRES_NEW)
  public void cancelIsolatedActivation(com.cimi.teams.session.api.MemberSessionIsolated event) {
    var pending = activationMapper.suspendedByMemberSession(event.memberSessionId());
    if (pending != null) approvalFacade.voidOpenTodosByActivation(pending, "GRANT_REVOKED");
    var active = activationMapper.selectInFlightByMemberSessionId(event.memberSessionId());
    if (active != null) publishCancelControl(active, "GRANT_REVOKED");
  }

  @EventListener
  public void onRoundtableTurnClosed(RoundtableTurnClosed event) {
    mailboxItemMapper.cancelRoundtableTurn(event.sessionId(), now());
  }

  /**
   * 监听路由决策事件，为目标 Agent 成员写入待办（含防抖窗口）并经 Outbox 发布 {@code mailbox.ready}。
   *
   * @param event 路由决策完成事件
   */
  @EventListener
  @Transactional(rollbackFor = Exception.class)
  public void onRouteDecided(RouteDecidedEvent event) {
    if (event == null || event.blockedByGuard() || event.targetMemberIds().isEmpty()) {
      return;
    }
    if ("EXPLICIT_MENTION".equals(event.ruleCode())) {
      var ref = imFacade.verificationReference(event.conversationId(), event.messageId());
      if (ref.isPresent()) {
        var requests =
            verificationDispatch.prepare(
                event.teamId(),
                ref.get(),
                event.conversationId(),
                event.targetMemberIds(),
                event.messageId(),
                event.chainDepth());
        if (!requests.isEmpty()) {
          enqueueItems(requests);
          return;
        }
      }
    }
    String teamSessionId = event.teamSessionId();
    if (teamSessionId == null || teamSessionId.isBlank()) {
      String kind = event.taskId() != null && !event.taskId().isBlank() ? "TASK" : "DISCUSSION";
      TeamSessionDto teamSession =
          sessionFacade.ensureTeamSession(
              event.teamId(), kind, event.conversationId(), event.taskId());
      teamSessionId = teamSession.id();
    }
    LocalDateTime availableAt = now().plusNanos(debounceMs * 1_000_000L);
    String triggerType =
        switch (event.ruleCode()) {
          case "ROUNDTABLE_TURN", "MODEL_AGENT", "LEADER_DEFAULT" -> event.ruleCode();
          default -> "MESSAGE_MENTION";
        };

    List<EnqueueMailboxItemCommand> commands = new ArrayList<>();
    for (String memberId : event.targetMemberIds()) {
      MemberSessionDto memberSession = sessionFacade.ensureMemberSession(teamSessionId, memberId);
      commands.add(
          new EnqueueMailboxItemCommand(
              memberSession.id(),
              memberId,
              teamSessionId,
              event.teamId(),
              triggerType,
              "MESSAGE",
              event.messageId(),
              event.taskId(),
              5,
              "MSG:" + event.messageId() + ":" + memberId,
              !"ROUNDTABLE_TURN".equals(triggerType),
              event.decisionId(),
              event.chainDepth(),
              availableAt));
    }
    enqueueItems(commands);
  }

  /**
   * 监听任务分配事件，当新执行者为 Agent 时立即写入 {@code TASK_ASSIGNED} 待办并唤醒。
   *
   * @param event 任务分配事件
   */
  @EventListener
  @Transactional(rollbackFor = Exception.class)
  public void onTaskAssigned(TaskAssignedEvent event) {
    if (event != null
        && event.previousAssigneeMemberId() != null
        && !event.previousAssigneeMemberId().equals(event.assigneeMemberId())) {
      String previous = event.previousAssigneeMemberId();
      mailboxItemMapper.cancelReassigned(event.taskId(), previous, now());
      for (var active : activationMapper.selectInFlightByTeamMemberId(previous)) {
        if (event.taskId().equals(active.getTaskId()))
          cancelSingle(active, "TASK_REASSIGNED", now());
      }
    }
    if (event == null
        || !"AGENT".equalsIgnoreCase(event.assigneeType())
        || event.assigneeMemberId() == null
        || event.assigneeMemberId().isBlank()) {
      return;
    }
    imFacade.ensureTaskAgent(event.teamId(), event.conversationId(), event.assigneeMemberId());
    TeamSessionDto teamSession =
        sessionFacade.ensureTeamSession(
            event.teamId(), "TASK", event.conversationId(), event.rootId());
    MemberSessionDto memberSession =
        sessionFacade.ensureMemberSession(teamSession.id(), event.assigneeMemberId());
    EnqueueMailboxItemCommand cmd =
        new EnqueueMailboxItemCommand(
            memberSession.id(),
            event.assigneeMemberId(),
            teamSession.id(),
            event.teamId(),
            "TASK_ASSIGNED",
            "TASK",
            event.taskId(),
            event.taskId(),
            3,
            "TASK_ASSIGNED:"
                + event.taskId()
                + ":"
                + event.assigneeMemberId()
                + ":"
                + event.eventId(),
            true,
            event.eventId(),
            0,
            now());
    enqueueItems(List.of(cmd));
  }

  /**
   * 监听消息撤回事件，取消该消息触发且尚未领取的 {@code READY} 待办。
   *
   * @param event 消息撤回事件
   */
  @EventListener
  @Transactional(rollbackFor = Exception.class)
  public void onMessageRecalled(MessageRecalledEvent event) {
    if (event == null || event.messageId() == null || event.messageId().isBlank()) {
      return;
    }
    int cancelled =
        mailboxItemMapper.cancelReadyByTriggerRef(
            "MESSAGE", event.messageId(), "MESSAGE_RECALLED", now());
    if (cancelled > 0) {
      log.info("消息撤回取消未领待办: messageId={}, cancelled={}", event.messageId(), cancelled);
    }
  }

  /**
   * 监听任务暂停事件，按 R27 同事务取消会话内 {@code chain_depth > 0} 的 {@code READY} 待办并取消在途 Turn。
   *
   * @param event 任务暂停事件
   */
  @EventListener
  @Transactional(rollbackFor = Exception.class)
  public void onTaskPaused(TaskPausedEvent event) {
    if (event == null) {
      return;
    }
    cascadeCancelForTaskSession(
        event.teamId(), event.rootId(), event.conversationId(), event.reason());
  }

  /**
   * 监听任务取消事件，按 R27 同事务取消会话内 {@code chain_depth > 0} 的 {@code READY} 待办并取消在途 Turn。
   *
   * @param event 任务取消事件
   */
  @EventListener
  @Transactional(rollbackFor = Exception.class)
  public void onTaskCancelled(TaskCancelledEvent event) {
    if (event == null) {
      return;
    }
    var now = now();
    dispatch.cancelTask(event.taskId(), now);
    if (event.cancelledSubtaskIds() != null)
      event.cancelledSubtaskIds().forEach(id -> dispatch.cancelTask(id, now));
    cascadeCancelForTaskSession(
        event.teamId(), event.rootId(), event.conversationId(), event.reason());
  }

  /**
   * 监听团队 Agent 成员暂停事件，按 R27 同事务取消该成员 {@code chain_depth > 0} 的 {@code READY} 待办并取消在途 Turn。
   *
   * @param event 成员暂停/恢复事件
   */
  @EventListener
  @Transactional(rollbackFor = Exception.class)
  public void onTeamMemberPaused(TeamMemberPausedEvent event) {
    if (event == null || !event.paused()) {
      return;
    }
    String reason =
        (event.reason() == null || event.reason().isBlank()) ? "MEMBER_PAUSED" : event.reason();
    cancelSuspensions(null, event.memberId(), null, "MEMBER_PAUSED");
    mailboxItemMapper.cancelChainReadyByTeamMember(event.memberId(), reason, now());
    List<ActivationEntity> inFlight =
        activationMapper.selectInFlightByTeamMemberId(event.memberId());
    for (ActivationEntity activation : inFlight) {
      publishCancelControl(activation, reason);
    }
  }

  @EventListener
  @Transactional
  public void resumeDecided(TodoDecidedEvent event) {
    if ("PERMISSION_APPROVAL".equals(event.kind()))
      resumePermission(event.activationId(), event.todoId());
  }

  @EventListener
  @Transactional
  public void resumeExpired(com.cimi.teams.approval.api.PermissionExpired event) {
    resumePermission(event.activationId(), event.todoId());
  }

  @EventListener
  @Transactional
  public void discardVoided(com.cimi.teams.approval.api.TodoVoidedEvent event) {
    if ("PERMISSION_APPROVAL".equals(event.kind()))
      activationMapper.takeSuspension(event.activationId(), event.todoId());
  }

  private void resumePermission(String id, String todo) {
    var a = activationMapper.takeSuspension(id, todo);
    if (a == null) return;
    enqueueItems(
        List.of(
            new EnqueueMailboxItemCommand(
                a.getMemberSessionId(),
                a.getTeamMemberId(),
                a.getTeamSessionId(),
                a.getTeamId(),
                "PERMISSION_RESUME",
                "PERMISSION_TODO",
                todo,
                a.getTaskId(),
                0,
                "RESUME:" + todo,
                false,
                a.getId(),
                a.getChainDepth(),
                now())));
  }

  private void cancelSuspensions(String session, String member, String id, String reason) {
    for (String waiting : activationMapper.waiting(session, member, id))
      approvalFacade.voidOpenTodosByActivation(waiting, reason);
  }

  /**
   * 监听真人待办已决出事件：事务提交后将工具权限审批结果经 {@link WorkerControlBus} 实时推送至 Worker（R17）。
   *
   * @param event 待办决出事件
   */
  @org.springframework.transaction.event.TransactionalEventListener(
      phase = org.springframework.transaction.event.TransactionPhase.AFTER_COMMIT)
  public void onTodoDecided(TodoDecidedEvent event) {
    if (event == null || event.activationId() == null || event.activationId().isBlank()) {
      return;
    }
    if ("PERMISSION_APPROVAL".equalsIgnoreCase(event.kind())
        || "TOOL_PERMISSION".equalsIgnoreCase(event.kind())) {
      ActivationEntity activation = activationMapper.selectById(event.activationId());
      if (activation != null && !MailboxDomainRules.isTerminalActivation(activation.getStatus())) {
        String toolCallId =
            agentFacade
                .getDecisionByTodoId(event.todoId())
                .map(PermissionDecisionDto::toolCallId)
                .orElse("");
        workerControlBus.publish(
            new ControlCommandDto(
                IdGenerator.nextId(),
                CMD_PERMISSION_DECIDED,
                activation.getWorkerId(),
                activation.getId(),
                activation.getMemberSessionId(),
                event.comment(),
                event.todoId(),
                toolCallId,
                event.decision(),
                "HUMAN"));
      }
    }
  }

  // ============================================================================
  // MailboxFacade 核心实现
  // ============================================================================

  @Override
  @Transactional(rollbackFor = Exception.class)
  public List<MailboxItemDto> enqueueItems(List<EnqueueMailboxItemCommand> commands) {
    if (commands == null || commands.isEmpty()) {
      return List.of();
    }
    LocalDateTime currentTime = now();
    List<MailboxItemDto> inserted = new ArrayList<>();
    Map<String, List<MailboxItemEntity>> bySession = new LinkedHashMap<>();
    Map<String, String> sessionTeamMap = new LinkedHashMap<>();

    for (EnqueueMailboxItemCommand cmd : commands) {
      if (cmd == null
          || isBlank(cmd.memberSessionId())
          || isBlank(cmd.teamMemberId())
          || isBlank(cmd.teamSessionId())
          || isBlank(cmd.dedupKey())) {
        throw new BizException(CommonErrorCode.COMMON_4000, "待办入队必填参数缺失");
      }
      MailboxItemEntity existing =
          mailboxItemMapper.selectOne(
              new QueryWrapper<MailboxItemEntity>().eq("dedup_key", cmd.dedupKey()));
      if (existing != null) {
        continue;
      }

      MailboxItemEntity entity = new MailboxItemEntity();
      entity.setId(IdGenerator.nextId());
      entity.setMemberSessionId(cmd.memberSessionId());
      entity.setTeamMemberId(cmd.teamMemberId());
      entity.setTeamSessionId(cmd.teamSessionId());
      entity.setTriggerType(cmd.triggerType());
      entity.setTriggerRefType(cmd.triggerRefType());
      entity.setTriggerRefId(cmd.triggerRefId());
      entity.setTaskId(cmd.taskId());
      entity.setPriority(cmd.priority());
      entity.setDedupKey(cmd.dedupKey());
      entity.setMergeable(cmd.mergeable());
      entity.setCausationId(cmd.causationId());
      entity.setChainDepth(Math.max(cmd.chainDepth(), 0));
      entity.setStatus(MailboxItemStatus.READY.name());
      entity.setAttempt(0);
      entity.setAvailableAt(cmd.availableAt() != null ? cmd.availableAt() : currentTime);
      entity.setVersion(0);
      mailboxItemMapper.insert(entity);

      inserted.add(toMailboxItemDto(entity));
      bySession.computeIfAbsent(cmd.memberSessionId(), ignored -> new ArrayList<>()).add(entity);
      if (!isBlank(cmd.teamId())) {
        sessionTeamMap.put(cmd.memberSessionId(), cmd.teamId());
        teamSessionToTeamCache.put(cmd.teamSessionId(), cmd.teamId());
      }
    }

    for (Map.Entry<String, List<MailboxItemEntity>> entry : bySession.entrySet()) {
      String memberSessionId = entry.getKey();
      List<MailboxItemEntity> sessionItems = entry.getValue();
      int topPriority =
          sessionItems.stream()
              .mapToInt(item -> item.getPriority() != null ? item.getPriority() : 5)
              .min()
              .orElse(5);
      appendMailboxReadyOutbox(
          memberSessionId,
          sessionTeamMap.getOrDefault(memberSessionId, ""),
          sessionItems.size(),
          topPriority);
    }

    return inserted;
  }

  /** Commit the queue annotation before returning gRPC RESOURCE_EXHAUSTED. */
  static final class TeamFull extends BizException {
    private static final long serialVersionUID = 1L;

    TeamFull() {
      super(TeamsErrorCode.MB_4291, "团队并发执行数已达上限，请等待唤醒重试");
    }
  }

  @Override
  @Transactional(rollbackFor = Exception.class, noRollbackFor = TeamFull.class)
  public ClaimBatchResultDto claimBatch(String memberSessionId, String workerId, int maxItems) {
    if (isBlank(memberSessionId) || isBlank(workerId)) {
      throw new BizException(CommonErrorCode.COMMON_4000, "memberSessionId 和 workerId 不能为空");
    }
    MemberSessionDto memberSession =
        sessionFacade
            .findMemberSessionById(memberSessionId)
            .orElseThrow(() -> new BizException(CommonErrorCode.COMMON_4040, "成员会话不存在"));
    if (!"ACTIVE".equalsIgnoreCase(memberSession.status())) {
      dispatch.sessionUnavailable(memberSessionId);
      return ClaimBatchResultDto.empty(memberSessionId);
    }

    int effectiveLimit = MailboxDomainRules.normalizeClaimMaxItems(maxItems);
    LocalDateTime currentTime = now();

    // R16: 先查到期可领待办；空批次直接返回，不递增 fencing_token、不占租约、不建 Activation
    List<MailboxItemEntity> readyItems =
        mailboxItemMapper.selectReadyBatch(memberSessionId, currentTime, effectiveLimit, null);
    if (readyItems.isEmpty()) {
      return ClaimBatchResultDto.empty(memberSessionId);
    }

    String firstTaskId =
        readyItems.stream()
            .map(MailboxItemEntity::getTaskId)
            .filter(id -> !isBlank(id))
            .findFirst()
            .orElse(null);
    var scope = sessionFacade.findTeamSessionById(memberSession.teamSessionId());
    String teamId =
        scope
            .map(TeamSessionDto::teamId)
            .orElseGet(() -> resolveTeamId(memberSession.teamSessionId(), firstTaskId));
    String root = scope.map(TeamSessionDto::rootTaskId).orElse(null);
    if (root == null && firstTaskId != null)
      root = taskFacade.findTaskById(firstTaskId).map(TaskDto::rootId).orElse(null);
    if (isBlank(teamId)) return ClaimBatchResultDto.empty(memberSessionId);
    while (true) {
      var first = readyItems.get(0);
      boolean control =
          "PERMISSION_RESUME".equals(first.getTriggerType())
              || "STEER".equals(first.getTriggerType());
      var admission =
          dispatch.admit(
              teamId, scope.orElse(null), root, control ? List.of(first) : readyItems, now());
      if (!admission.items().isEmpty()) {
        readyItems = admission.items();
        break;
      }
      if (control || !admission.scanNext() || readyItems.size() < effectiveLimit)
        return ClaimBatchResultDto.empty(memberSessionId);
      var cursor = readyItems.get(readyItems.size() - 1);
      readyItems =
          mailboxItemMapper.selectReadyBatch(memberSessionId, currentTime, effectiveLimit, cursor);
      if (readyItems.isEmpty()) return ClaimBatchResultDto.empty(memberSessionId);
    }
    String batchTaskId = readyItems.get(0).getTaskId();

    // R16 / R22: 团队并发校验，排除处于审批等待中的 Activation
    if (!isBlank(teamId)) {
      int maxConcurrency = resolveMaxTeamConcurrency(teamId, scope.orElse(null));
      long activeCount = activationMapper.countExecuting(teamId);
      if (activeCount >= maxConcurrency) {
        dispatch.deferTeamConcurrency(
            readyItems,
            orgFacade.requireActiveTeam(teamId).projectId(),
            teamId,
            activeCount,
            maxConcurrency,
            now());
        throw new TeamFull();
      }
    }

    currentTime = now();
    // 确保租约行存在
    MailboxLeaseEntity lease = mailboxLeaseMapper.selectByMemberSessionId(memberSessionId);
    if (lease == null) {
      lease = new MailboxLeaseEntity();
      lease.setId(IdGenerator.nextId());
      lease.setMemberSessionId(memberSessionId);
      lease.setFencingToken(0L);
      mailboxLeaseMapper.insert(lease);
    }

    String activationId = IdGenerator.nextId();
    String requestId = IdGenerator.nextId();
    String draftId = IdGenerator.nextId();
    LocalDateTime leaseExpiresAt = currentTime.plus(leaseTtl);

    int acquired =
        mailboxLeaseMapper.acquireLeaseAtomic(
            memberSessionId, workerId, activationId, leaseExpiresAt, currentTime);
    if (acquired == 0) {
      throw new BizException(TeamsErrorCode.MB_4092, "成员会话已有有效租约");
    }

    MailboxLeaseEntity updatedLease = mailboxLeaseMapper.selectByMemberSessionId(memberSessionId);
    long fencingToken =
        updatedLease != null && updatedLease.getFencingToken() != null
            ? updatedLease.getFencingToken()
            : (lease.getFencingToken() != null ? lease.getFencingToken() + 1L : 1L);

    // R24: 换主时立即作废旧 Worker 绑定的 MCP 凭证
    sessionFacade.revokeCredentialIfHolderChanged(memberSessionId, workerId);

    // R25: 聚合本批待办最大 chain_depth
    List<Integer> depths = readyItems.stream().map(MailboxItemEntity::getChainDepth).toList();
    int aggregatedChainDepth = MailboxDomainRules.aggregateChainDepth(depths);
    int maxAttempt =
        readyItems.stream()
            .mapToInt(item -> item.getAttempt() != null ? item.getAttempt() : 0)
            .max()
            .orElse(0);
    int activationAttempt = maxAttempt + 1;

    ActivationEntity activation = new ActivationEntity();
    activation.setId(activationId);
    activation.setRequestId(requestId);
    activation.setMemberSessionId(memberSessionId);
    activation.setTeamMemberId(memberSession.teamMemberId());
    activation.setTeamSessionId(memberSession.teamSessionId());
    activation.setTeamId(teamId);
    activation.setTaskId(batchTaskId);
    activation.setParticipationMode(participation(readyItems, root).name());
    activation.setProviderCode(memberSession.providerCode());
    activation.setProviderSessionId(memberSession.providerSessionId());
    activation.setFencingToken(fencingToken);
    activation.setWorkerId(workerId);
    activation.setStatus(ActivationStatus.CLAIMED.name());
    activation.setChainDepth(aggregatedChainDepth);
    activation.setDraftId(draftId);
    activation.setAttempt(activationAttempt);
    activation.setYieldKind(YieldKind.NONE.name());
    activation.setWaitDurationMs(0L);
    activation.setClaimedAt(currentTime);
    activation.setStatusSeq(0);
    activationMapper.insert(activation);

    List<MailboxItemDto> claimedDtos = new ArrayList<>(readyItems.size());
    for (MailboxItemEntity item : readyItems) {
      item.setStatus(MailboxItemStatus.CLAIMED.name());
      item.setActivationId(activationId);
      item.setAttempt((item.getAttempt() != null ? item.getAttempt() : 0) + 1);
      if (mailboxItemMapper.updateById(item) != 1)
        throw new BizException(CommonErrorCode.COMMON_4090, "排队状态已变化");
      ActivationItemEntity link = new ActivationItemEntity();
      link.setId(IdGenerator.nextId());
      link.setActivationId(activationId);
      link.setMailboxItemId(item.getId());
      activationItemMapper.insert(link);

      claimedDtos.add(toMailboxItemDto(item));
    }

    TeamMemberDto memberDto =
        !isBlank(teamId)
            ? orgFacade.findMemberById(teamId, memberSession.teamMemberId()).orElse(null)
            : null;
    AgentProfileDto agentProfile =
        memberDto != null && !isBlank(memberDto.agentDefinitionId())
            ? agentFacade.findActiveProfile(memberDto.agentDefinitionId()).orElse(null)
            : null;
    String workspaceRootPath = resolveWorkspaceRootPath(teamId, batchTaskId);

    return new ClaimBatchResultDto(
        activationId,
        requestId,
        fencingToken,
        leaseExpiresAt,
        claimedDtos,
        memberSessionId,
        memberSession.teamSessionId(),
        memberSession.teamMemberId(),
        memberDto != null ? memberDto.displayName() : memberSession.teamMemberId(),
        memberSession.providerCode(),
        memberSession.providerSessionId(),
        agentProfile != null ? agentProfile.id() : null,
        agentProfile != null ? agentProfile.currentVersionNo() : 0,
        agentProfile != null ? agentProfile.model() : null,
        agentProfile != null ? agentProfile.instructions() : null,
        workspaceRootPath,
        draftId,
        activationAttempt);
  }

  @Override
  @Transactional(rollbackFor = Exception.class)
  public LocalDateTime renewLease(String memberSessionId, String activationId, long fencingToken) {
    if (isBlank(memberSessionId) || isBlank(activationId)) {
      throw new BizException(CommonErrorCode.COMMON_4000, "memberSessionId 和 activationId 不能为空");
    }
    LocalDateTime currentTime = now();
    LocalDateTime newExpiresAt = currentTime.plus(leaseTtl);
    int updated =
        mailboxLeaseMapper.renewLeaseAtomic(
            memberSessionId, activationId, fencingToken, newExpiresAt, currentTime);
    if (updated == 0) {
      throw new BizException(TeamsErrorCode.MB_4091, "fencing token 失效或租约已过期");
    }
    return newExpiresAt;
  }

  @Override
  @Transactional(rollbackFor = Exception.class)
  public void releaseLease(
      String memberSessionId, String activationId, long fencingToken, String reason) {
    if (isBlank(memberSessionId) || isBlank(activationId)) {
      throw new BizException(CommonErrorCode.COMMON_4000, "memberSessionId 和 activationId 不能为空");
    }
    LocalDateTime currentTime = now();
    int released =
        mailboxLeaseMapper.releaseLeaseAtomic(
            memberSessionId, activationId, fencingToken, currentTime);
    if (released == 0) {
      throw new BizException(TeamsErrorCode.MB_4091, "fencing token 校验失败，无法释放租约");
    }
    List<MailboxItemEntity> items = mailboxItemMapper.selectByActivationId(activationId);
    for (MailboxItemEntity item : items) {
      if (MailboxItemStatus.CLAIMED.name().equals(item.getStatus())) {
        item.setStatus(MailboxItemStatus.READY.name());
        item.setActivationId(null);
        item.setResultNote(reason);
        item.setAvailableAt(currentTime);
        mailboxItemMapper.updateById(item);
      }
    }
  }

  @Override
  @Transactional(rollbackFor = Exception.class)
  public AckBatchResultDto ackBatch(
      String activationId, long fencingToken, List<ItemAckCommand> acks) {
    if (isBlank(activationId)) {
      throw new BizException(CommonErrorCode.COMMON_4000, "activationId 不能为空");
    }
    ActivationEntity activation = activationMapper.selectById(activationId);
    if (activation == null) {
      throw new BizException(CommonErrorCode.COMMON_4040, "Activation 不存在");
    }
    LocalDateTime currentTime = now();
    int released =
        mailboxLeaseMapper.releaseLeaseByActivationAtomic(activationId, fencingToken, currentTime);
    if (released == 0) {
      throw new BizException(TeamsErrorCode.MB_4091, "fencing token 校验失败，无法确认批次");
    }

    if (acks != null) {
      for (ItemAckCommand ack : acks) {
        if (ack == null || isBlank(ack.itemId())) {
          continue;
        }
        MailboxItemEntity item = mailboxItemMapper.selectById(ack.itemId());
        if (item == null) {
          continue;
        }
        String result = ack.result() == null ? "DONE" : ack.result().trim().toUpperCase();
        switch (result) {
          case "DONE" -> {
            item.setStatus(MailboxItemStatus.DONE.name());
            item.setResultNote(ack.note());
          }
          case "SKIPPED" -> {
            item.setStatus(MailboxItemStatus.SKIPPED.name());
            item.setResultNote(ack.note());
          }
          case "FAILED_RETRYABLE" -> {
            int attempt = item.getAttempt() != null ? item.getAttempt() : 1;
            if (MailboxDomainRules.canRetry(attempt, MailboxDomainRules.DEFAULT_MAX_ATTEMPTS)) {
              Duration backoff = MailboxDomainRules.calculateRetryBackoff(attempt);
              item.setStatus(MailboxItemStatus.READY.name());
              item.setActivationId(null);
              item.setAvailableAt(currentTime.plus(backoff));
              item.setResultNote(ack.note());
            } else {
              item.setStatus(MailboxItemStatus.FAILED.name());
              item.setResultNote(ack.note());
            }
          }
          default -> {
            item.setStatus(MailboxItemStatus.FAILED.name());
            item.setResultNote(ack.note());
          }
        }
        mailboxItemMapper.updateById(item);
        activationItemMapper.markAcked(activationId, ack.itemId(), result, currentTime);
      }
    }

    boolean hasMoreReady =
        mailboxItemMapper.countReadyByMemberSession(activation.getMemberSessionId()) > 0;
    return new AckBatchResultDto(hasMoreReady);
  }

  @Override
  @Transactional(rollbackFor = Exception.class)
  public void reportActivationState(
      String activationId,
      long fencingToken,
      int statusSeq,
      String status,
      String providerSessionId,
      LocalDateTime at) {
    ActivationEntity activation = lockReport(activationId, fencingToken);
    int currentSeq = activation.getStatusSeq() != null ? activation.getStatusSeq() : 0;
    if (!MailboxDomainRules.shouldAcceptStatusReport(
        activation.getStatus(), currentSeq, statusSeq)) {
      return;
    }
    ActivationStatus parsed =
        ActivationStatus.parse(status)
            .orElseThrow(() -> new BizException(CommonErrorCode.COMMON_4000, "非法状态: " + status));
    activation.setStatus(parsed.name());
    activation.setStatusSeq(statusSeq);
    if (!isBlank(providerSessionId)) {
      activation.setProviderSessionId(providerSessionId);
      sessionFacade.updateProviderSessionId(activation.getMemberSessionId(), providerSessionId);
    }
    if (parsed == ActivationStatus.RUNNING && activation.getStartedAt() == null) {
      activation.setStartedAt(at != null ? at : now());
    }
    activationMapper.updateById(activation);
  }

  private ActivationEntity lockReport(String activationId, long fencingToken) {
    var activation = activationMapper.lockForReport(activationId, fencingToken, now());
    if (activation == null) throw new BizException(TeamsErrorCode.MB_4091, "租约无效或已过期");
    return activation;
  }

  @Override
  @Transactional(rollbackFor = Exception.class)
  public void recordStreamProgress(
      String activationId,
      long fencingToken,
      long seq,
      String draftId,
      int attempt,
      String frameType,
      String deltaText,
      String toolCallId,
      String toolTitle,
      String toolKind,
      String toolStatus,
      List<Map<String, Object>> planEntries) {
    ActivationEntity activation;
    if ("STREAM_TOOL".equals(frameType)) {
      if (seq <= 0 || isBlank(toolCallId))
        throw new BizException(CommonErrorCode.COMMON_4000, "工具事件缺少有效序号或调用 ID");
      activation = lockReport(activationId, fencingToken);
      if (MailboxDomainRules.isTerminalActivation(activation.getStatus())
          || (!isBlank(draftId) && !draftId.equals(activation.getDraftId()))
          || (attempt > 0 && attempt != activation.getAttempt()))
        throw new BizException(TeamsErrorCode.MB_4091, "执行已结束或草稿轮次不匹配");
      if (activationMapper.appendTool(
              activationId,
              activation.getAttempt(),
              seq,
              toolCallId,
              toolTitle,
              toolKind,
              toolStatus,
              now())
          == 0) return;
    } else {
      verifyFencingOrThrow(activationId, fencingToken);
      activation = activationMapper.selectById(activationId);
    }
    if (activation == null) throw new BizException(CommonErrorCode.COMMON_4040, "Activation 不存在");
    String conversationId = resolveConversationId(activation);
    if (isBlank(conversationId)) {
      return;
    }
    imFacade.publishStreamFrame(
        new StreamFrameCommand(
            frameType,
            conversationId,
            !isBlank(draftId) ? draftId : activation.getDraftId(),
            activationId,
            activation.getTeamMemberId(),
            attempt > 0 ? attempt : (activation.getAttempt() != null ? activation.getAttempt() : 1),
            null,
            deltaText,
            toolCallId,
            toolTitle,
            toolKind,
            toolStatus,
            planEntries,
            false,
            null,
            null));
  }

  @Override
  @Transactional(rollbackFor = Exception.class)
  public CompleteTurnResultDto completeTurn(CompleteTurnCommand command) {
    if (command == null || isBlank(command.activationId())) {
      throw new BizException(CommonErrorCode.COMMON_4000, "CompleteTurnCommand 不能为空");
    }
    // R18: 统一 fencing 校验
    verifyFencingOrThrow(command.activationId(), command.fencingToken());

    ActivationEntity activation = activationMapper.selectById(command.activationId());
    if (activation == null) {
      throw new BizException(CommonErrorCode.COMMON_4040, "Activation 不存在");
    }
    ActivationStatus outcome =
        ActivationStatus.parse(command.outcome())
            .filter(ActivationStatus::isTerminal)
            .orElseThrow(
                () ->
                    new BizException(
                        CommonErrorCode.COMMON_4000, "非法终态 outcome: " + command.outcome()));

    LocalDateTime currentTime = now();
    LocalDateTime endedAt = command.endedAt() != null ? command.endedAt() : currentTime;
    YieldKind yieldKind = YieldKind.parseOrDefault(command.yieldKind());

    HumanTodoDto suspended = null;
    if (yieldKind == YieldKind.YIELD_SUSPEND) {
      if (outcome != ActivationStatus.YIELDED
          || isBlank(activation.getProviderSessionId())
          || !agentFacade.supportsSuspend(activation.getProviderCode())
          || !isBlank(command.finalText()))
        throw new BizException(CommonErrorCode.COMMON_4090, "挂起需要可恢复的提供方会话、YIELDED 终态且不能提交最终文本");
      suspended = approvalFacade.lockPermissionForSuspend(activation.getId());
    }

    // R7: 非终态 CAS 保证幂等，更新 0 行说明已终态，直接返回已有 final_message_id
    int updated =
        activationMapper.completeTurnCas(
            activation.getId(),
            outcome.name(),
            command.stopReason(),
            yieldKind.name(),
            command.retryable(),
            command.errorCode(),
            command.errorMessage(),
            activation.getFinalMessageId(),
            command.inputTokens(),
            command.outputTokens(),
            command.activeExecMs(),
            Math.max(command.waitDurationMs(), 0L),
            endedAt,
            currentTime);
    if (updated == 0) {
      return new CompleteTurnResultDto(activation.getFinalMessageId(), 0L, true);
    }

    // R21: Activation 进入终态时，同事务作废其名下全部未决真人待办与未决权限决策
    if (suspended == null) {
      approvalFacade.voidOpenTodosByActivation(activation.getId(), "ACTIVATION_ENDED");
      agentFacade.voidOpenDecisionsByActivation(activation.getId());
    } else {
      if (activationMapper.suspend(activation.getId(), suspended.id()) != 1)
        throw new BizException(CommonErrorCode.COMMON_4090);
      // 让出时一次提交整批，释放旧租约。审批可能已经抢先提交。
      ackBatch(
          activation.getId(),
          command.fencingToken(),
          mailboxItemMapper.selectByActivationId(activation.getId()).stream()
              .map(item -> new ItemAckCommand(item.getId(), "DONE", "YIELD_SUSPEND"))
              .toList());
      if (!"OPEN".equals(suspended.status())) resumePermission(activation.getId(), suspended.id());
    }

    String conversationId = resolveConversationId(activation);
    boolean hasFinalText = !isBlank(command.finalText());
    String effectiveDraftId =
        !isBlank(command.draftId()) ? command.draftId() : activation.getDraftId();
    int effectiveAttempt =
        command.attempt() > 0
            ? command.attempt()
            : (activation.getAttempt() != null ? activation.getAttempt() : 1);

    MessageDto finalMessage = null;
    if (hasFinalText
        && !isBlank(conversationId)
        && (outcome == ActivationStatus.SUCCEEDED || outcome == ActivationStatus.YIELDED)) {
      Map<String, Object> content = new LinkedHashMap<>();
      content.put("markdown", command.finalText());
      content.put(
          "participationMode", ParticipationMode.parse(activation.getParticipationMode()).name());
      finalMessage =
          imFacade.sendMessage(
              new SendMessageCommand(
                  conversationId,
                  "complete:" + activation.getId(),
                  activation.getTeamMemberId(),
                  "AGENT",
                  "AGENT_OUTPUT",
                  "NORMAL",
                  content,
                  command.finalText(),
                  List.of(),
                  null,
                  null,
                  "ACTIVATION",
                  activation.getId(),
                  activation.getChainDepth() != null ? activation.getChainDepth() : 0,
                  activation.getId(),
                  effectiveDraftId,
                  effectiveAttempt,
                  false));
      activationMapper.updateFinalMessageId(activation.getId(), finalMessage.id(), currentTime);
    }

    // R6: 按终态与文本情况向 IM 流式通道发送 STREAM_END / STREAM_ABORT
    if (!isBlank(conversationId) && !isBlank(effectiveDraftId)) {
      String frameType = MailboxDomainRules.resolveTerminalStreamFrameType(outcome, hasFinalText);
      String abortReason =
          MailboxDomainRules.FRAME_STREAM_ABORT.equals(frameType)
              ? (outcome == ActivationStatus.YIELDED ? "YIELDED" : outcome.name())
              : null;
      imFacade.publishStreamFrame(
          new StreamFrameCommand(
              frameType,
              conversationId,
              effectiveDraftId,
              activation.getId(),
              activation.getTeamMemberId(),
              effectiveAttempt,
              null,
              null,
              null,
              null,
              null,
              null,
              null,
              finalMessage != null,
              abortReason,
              finalMessage));
    }

    // R19: 仅 SUCCEEDED / YIELDED 推进 consumed_seq
    Optional<MemberSessionDto> memberSessionOpt =
        sessionFacade.findMemberSessionById(activation.getMemberSessionId());
    long currentConsumedSeq = memberSessionOpt.map(MemberSessionDto::consumedSeq).orElse(0L);
    if (MailboxDomainRules.shouldAdvanceConsumedSeq(
        outcome, currentConsumedSeq, command.consumedSeq())) {
      sessionFacade.advanceConsumedSeq(activation.getMemberSessionId(), command.consumedSeq());
    }

    // R7: 用量记账（含 active_exec_ms）
    if (!isBlank(activation.getTeamId())) {
      budgetFacade.recordUsage(
          new RecordUsageCommand(
              activation.getTeamId(),
              activation.getTeamSessionId(),
              activation.getTaskId(),
              resolveRootTaskId(activation),
              activation.getTeamMemberId(),
              activation.getId(),
              "TURN",
              command.model(),
              Math.max(command.inputTokens(), 0L),
              Math.max(command.outputTokens(), 0L),
              Math.max(command.cachedTokens(), 0L),
              Math.max(command.durationMs(), 0L),
              Math.max(command.activeExecMs(), 0L)));
    }

    return new CompleteTurnResultDto(
        finalMessage != null ? finalMessage.id() : null,
        finalMessage != null ? finalMessage.seq() : 0L,
        false);
  }

  @Override
  @Transactional(rollbackFor = Exception.class)
  public ActivationDto cancelActivation(String activationId, String reason, String operatorId) {
    if (isBlank(activationId)) {
      throw new BizException(CommonErrorCode.COMMON_4000, "activationId 不能为空");
    }
    ActivationEntity activation = activationMapper.selectById(activationId);
    if (activation == null) {
      throw new BizException(CommonErrorCode.COMMON_4040, "Activation 不存在");
    }
    LocalDateTime currentTime = now();
    String effectiveReason = isBlank(reason) ? "USER_CANCELLED" : reason;

    // R27: 同事务取消该会话内所有 chain_depth > 0 的 READY 待办
    mailboxItemMapper.cancelChainReadyByTeamSession(
        activation.getTeamSessionId(), effectiveReason, currentTime);

    cancelSuspensions(null, null, activationId, "ACTIVATION_CANCELLED");
    return cancelSingle(activation, effectiveReason, currentTime);
  }

  private ActivationDto cancelSingle(
      ActivationEntity activation, String effectiveReason, LocalDateTime currentTime) {
    if (!MailboxDomainRules.isTerminalActivation(activation.getStatus())) {
      int updated =
          activationMapper.completeTurnCas(
              activation.getId(),
              ActivationStatus.CANCELLED.name(),
              "cancelled",
              YieldKind.NONE.name(),
              false,
              "CANCELLED",
              effectiveReason,
              activation.getFinalMessageId(),
              activation.getInputTokens(),
              activation.getOutputTokens(),
              activation.getActiveExecMs(),
              activation.getWaitDurationMs() != null ? activation.getWaitDurationMs() : 0L,
              currentTime,
              currentTime);
      if (updated > 0) {
        approvalFacade.voidOpenTodosByActivation(activation.getId(), "ACTIVATION_CANCELLED");
        agentFacade.voidOpenDecisionsByActivation(activation.getId());
        publishCancelControl(activation, effectiveReason);
        activation.setStatus(ActivationStatus.CANCELLED.name());
        activation.setStopReason("cancelled");
        activation.setEndedAt(currentTime);
      }
    }
    return toActivationDto(activation);
  }

  @Override
  public ActivationDetailDto getActivationDetail(String activationId) {
    if (isBlank(activationId)) {
      throw new BizException(CommonErrorCode.COMMON_4000, "activationId 不能为空");
    }
    ActivationEntity activation = activationMapper.selectById(activationId);
    if (activation == null) {
      throw new BizException(CommonErrorCode.COMMON_4040, "Activation 不存在");
    }

    var timeline = activationMapper.timeline(activationId);
    var toolCalls = activationMapper.toolEvents(activationId);
    if (toolCalls.isEmpty())
      toolCalls =
          imFacade
              .getStreamSnapshot(activationId)
              .map(StreamSnapshotDto::tools)
              .orElseGet(List::of);

    List<MailboxItemDto> triggers =
        mailboxItemMapper.selectByActivationId(activationId).stream()
            .map(this::toMailboxItemDto)
            .toList();

    var decisions =
        agentFacade.decisionsForActivation(activationId).stream()
            .map(
                decision -> {
                  Map<String, Object> summary = new LinkedHashMap<>();
                  summary.put("toolKind", decision.toolKind());
                  summary.put("title", decision.toolTitle());
                  summary.put("decision", decision.decision());
                  summary.put("source", decision.source());
                  summary.put("decidedBy", decision.decidedBy());
                  summary.put("decidedAt", decision.decidedAt());
                  return summary;
                })
            .toList();
    return new ActivationDetailDto(
        toActivationDto(activation),
        timeline,
        toolCalls,
        decisions,
        triggers,
        ParticipationMode.parse(activation.getParticipationMode()).name(),
        ParticipationPolicy.tools(activation.getParticipationMode()));
  }

  @Override
  public List<ActivationDto> listTeamActivations(String teamId, String status, int limit) {
    if (isBlank(teamId)) {
      throw new BizException(CommonErrorCode.COMMON_4000, "teamId 不能为空");
    }
    int effectiveLimit = limit <= 0 ? DEFAULT_LIST_LIMIT : Math.min(limit, MAX_LIST_LIMIT);
    return activationMapper.selectByTeamId(teamId, status, effectiveLimit).stream()
        .map(this::toActivationDto)
        .toList();
  }

  @Override
  public Optional<StreamSnapshotDto> getStreamSnapshot(String activationId) {
    if (isBlank(activationId)) {
      return Optional.empty();
    }
    return imFacade.getStreamSnapshot(activationId);
  }

  @Override
  public ActivationContextDto getActivationContext(
      String activationId, long fencingToken, boolean forceBootstrap) {
    verifyFencingOrThrow(activationId, fencingToken);
    ActivationEntity activation = activationMapper.selectById(activationId);
    if (activation == null) {
      throw new BizException(CommonErrorCode.COMMON_4040, "Activation 不存在");
    }
    MemberSessionDto memberSession =
        sessionFacade
            .findMemberSessionById(activation.getMemberSessionId())
            .orElseThrow(() -> new BizException(CommonErrorCode.COMMON_4040, "成员会话不存在"));
    String teamId =
        !isBlank(activation.getTeamId())
            ? activation.getTeamId()
            : resolveTeamId(memberSession.teamSessionId(), activation.getTaskId());
    String conversationId = resolveConversationId(activation);

    TeamSummaryDto teamSummary =
        !isBlank(teamId) ? orgFacade.findTeamById(teamId).orElse(null) : null;
    CollabDefinitionDto collabDef =
        !isBlank(teamId)
            ? sessionFacade
                .findTeamSessionById(memberSession.teamSessionId())
                .map(s -> definitionFacade.versionForTeam(teamId, s.collabDefinitionVersionId()))
                .orElseGet(() -> definitionFacade.getEffectiveDefinitionForTeam(teamId))
            : null;
    List<TeamMemberDto> activeMembers =
        !isBlank(teamId) ? orgFacade.listActiveMembers(teamId) : List.of();
    TeamMemberDto currentMember =
        activeMembers.stream()
            .filter(m -> m.id().equals(activation.getTeamMemberId()))
            .findFirst()
            .orElse(null);

    TaskDto task =
        !isBlank(activation.getTaskId())
            ? taskFacade.findTaskById(activation.getTaskId()).orElse(null)
            : null;

    long historyAfter =
        isBlank(conversationId)
            ? 0L
            : imFacade.agentHistoryAfter(conversationId, activation.getTeamMemberId());
    MessagePageDto deltaPage =
        !isBlank(conversationId)
            ? imFacade.readMessagesAfterSeq(
                conversationId,
                Math.max(historyAfter, memberSession.consumedSeq()),
                DEFAULT_DELTA_MESSAGE_LIMIT,
                true)
            : new MessagePageDto(
                List.of(), memberSession.consumedSeq(), false, memberSession.consumedSeq());

    List<MailboxItemDto> triggers =
        mailboxItemMapper.selectByActivationId(activationId).stream()
            .map(this::toMailboxItemDto)
            .toList();

    ContextSummaryDto latestSummary =
        !isBlank(conversationId)
            ? contextFacade
                .getLatestSummary(conversationId)
                .filter(s -> historyAfter == 0 || s.fromSeq() > historyAfter)
                .orElse(null)
            : null;

    ActivationEntity latestTerminal =
        activationMapper.selectLatestTerminalByMemberSessionId(activation.getMemberSessionId());
    boolean previousTurnInterrupted =
        latestTerminal != null
            && (ActivationStatus.FAILED.name().equals(latestTerminal.getStatus())
                || ActivationStatus.CANCELLED.name().equals(latestTerminal.getStatus()));
    boolean bootstrap = forceBootstrap || isBlank(memberSession.providerSessionId());

    String responseMode =
        collabDef != null && collabDef.routingPolicy() != null
            ? (collabDef.routingPolicy().leaderDefaultForHumanEnabled()
                ? "LEADER_MANAGED"
                : "MENTION_ONLY")
            : "LEADER_MANAGED";
    if (collabDef != null && "ROUNDTABLE".equals(collabDef.mode())) responseMode = "ROUNDTABLE";
    long nextSeq = deltaPage.nextSeq() != null ? deltaPage.nextSeq() : memberSession.consumedSeq();

    return new ActivationContextDto(
        bootstrap,
        teamId,
        teamSummary != null ? teamSummary.name() : "",
        conversationId != null ? conversationId : "",
        responseMode,
        collabDef != null && collabDef.instructions() != null ? collabDef.instructions() : "",
        ParticipationPolicy.tools(activation.getParticipationMode()),
        currentMember,
        activeMembers,
        task,
        deltaPage.items(),
        triggers,
        latestSummary,
        nextSeq,
        previousTurnInterrupted);
  }

  @Override
  @Transactional(rollbackFor = Exception.class)
  public IssuedMcpEndpointDto issueMcpCredential(
      String memberSessionId, String activationId, long fencingToken) {
    verifyFencingOrThrow(activationId, fencingToken);
    MailboxLeaseEntity lease = mailboxLeaseMapper.selectByActivationId(activationId);
    if (lease == null || !memberSessionId.equals(lease.getMemberSessionId())) {
      throw new BizException(TeamsErrorCode.MB_4091, "租约与成员会话不匹配");
    }
    IssuedMcpCredentialDto issued =
        sessionFacade.issueMcpCredential(
            memberSessionId, lease.getHolderWorkerId(), DEFAULT_MCP_CREDENTIAL_TTL);
    return new IssuedMcpEndpointDto(mcpServerUrl, issued.rawToken());
  }

  @Override
  @Transactional(rollbackFor = Exception.class)
  public PermissionRequestResultDto requestPermission(PermissionRequestCommand command) {
    if (command == null || isBlank(command.activationId()) || isBlank(command.toolCallId())) {
      throw new BizException(CommonErrorCode.COMMON_4000, "权限请求必填参数缺失");
    }
    verifyFencingOrThrow(command.activationId(), command.fencingToken());
    ActivationEntity activation =
        activationMapper.lockForReport(command.activationId(), command.fencingToken(), now());
    if (activation == null) throw new BizException(TeamsErrorCode.MB_4091);
    if (!ParticipationPolicy.permitsRequest(
        activation.getParticipationMode(), command.toolKind())) {
      return new PermissionRequestResultDto("DECIDED", "REJECT_ONCE", "PLATFORM_DENY", null, null);
    }
    TeamMemberDto memberDto =
        !isBlank(activation.getTeamId())
            ? orgFacade
                .findMemberById(activation.getTeamId(), activation.getTeamMemberId())
                .orElse(null)
            : null;
    String agentDefId = memberDto != null ? memberDto.agentDefinitionId() : "";

    PermissionDecisionDto evaluated =
        agentFacade.evaluateToolPermission(
            new EvaluatePermissionCommand(
                agentDefId,
                null,
                activation.getId(),
                activation.getMemberSessionId(),
                command.toolCallId(),
                command.toolKind(),
                command.title(),
                command.argsDigest(),
                command.rulePatternHint(),
                null));

    if ("DECIDED".equalsIgnoreCase(evaluated.status())) {
      return new PermissionRequestResultDto(
          "DECIDED", evaluated.decision(), evaluated.source(), null, null);
    }

    var prior = approvalFacade.findTodoById(evaluated.todoId());
    if (prior.isPresent()) {
      var saved = prior.get();
      if (!activation.getId().equals(saved.activationId())
          || !evaluated.id().equals(saved.targetId())
          || !"PERMISSION_APPROVAL".equals(saved.kind()))
        throw new BizException(CommonErrorCode.COMMON_4090);
      if (!"OPEN".equals(saved.status()))
        return new PermissionRequestResultDto(
            "DECIDED", "REJECT_ONCE", saved.status(), saved.id(), saved.dueAt());
      return new PermissionRequestResultDto(
          "PENDING", null, evaluated.source(), saved.id(), saved.dueAt());
    }
    // 需人工审批：同事务创建 PERMISSION_APPROVAL 真人待办，并记录 R22 审批等待状态
    LocalDateTime expiresAt = now().plus(DEFAULT_PERMISSION_TODO_TTL);
    String assigneeUserId = resolvePermissionApproverUserId(activation.getTeamId());
    HumanTodoDto todo =
        approvalFacade.createPermissionTodo(
            evaluated.todoId(),
            new CreateHumanTodoCommand(
                "PERMISSION_APPROVAL",
                isBlank(command.title()) ? ("工具权限申请: " + command.toolKind()) : command.title(),
                "{}",
                activation.getTeamId(),
                activation.getTeamSessionId(),
                activation.getTaskId(),
                "PERMISSION_DECISION",
                evaluated.id(),
                null,
                activation.getTeamMemberId(),
                activation.getId(),
                assigneeUserId,
                assigneeUserId,
                expiresAt,
                null,
                activation.getTeamMemberId()));

    String effectiveTodoId = !isBlank(todo.id()) ? todo.id() : evaluated.todoId();
    return new PermissionRequestResultDto(
        "PENDING", null, evaluated.source(), effectiveTodoId, expiresAt);
  }

  @Override
  public PermissionDecisionQueryResultDto getPermissionDecision(
      String activationId, long fencingToken, String todoId) {
    verifyFencingOrThrow(activationId, fencingToken);
    // 只有当前批次实际领取的恢复项可以读取原 Turn 的决定。
    String owner =
        mailboxItemMapper.selectByActivationId(activationId).stream()
            .filter(
                i ->
                    "PERMISSION_RESUME".equals(i.getTriggerType())
                        && "PERMISSION_TODO".equals(i.getTriggerRefType())
                        && "CLAIMED".equals(i.getStatus())
                        && i.getTriggerRefId().equals(todoId))
            .map(MailboxItemEntity::getCausationId)
            .findFirst()
            .orElse(activationId);
    Optional<PermissionDecisionDto> decisionOpt = agentFacade.getDecisionByTodoId(todoId);
    if (decisionOpt.isPresent()) {
      PermissionDecisionDto dto = decisionOpt.get();
      if (!owner.equals(dto.activationId())) throw new BizException(CommonErrorCode.COMMON_4040);
      if ("DECIDED".equals(dto.status()))
        return new PermissionDecisionQueryResultDto(dto.status(), dto.decision(), dto.source());
    }
    Optional<HumanTodoDto> todoOpt = approvalFacade.findTodoById(todoId);
    if (todoOpt.isPresent()) {
      HumanTodoDto todo = todoOpt.get();
      if (!owner.equals(todo.activationId()) || !"PERMISSION_APPROVAL".equals(todo.kind()))
        throw new BizException(CommonErrorCode.COMMON_4040);
      if ("VOIDED".equalsIgnoreCase(todo.status())) {
        return new PermissionDecisionQueryResultDto("DECIDED", null, "VOIDED");
      }
      if ("EXPIRED".equalsIgnoreCase(todo.status())) {
        return new PermissionDecisionQueryResultDto("DECIDED", "REJECT_ONCE", "TIMEOUT");
      }
      if ("DECIDED".equalsIgnoreCase(todo.status())) {
        return new PermissionDecisionQueryResultDto("DECIDED", todo.decision(), "HUMAN");
      }
    }
    return new PermissionDecisionQueryResultDto("PENDING", null, null);
  }

  @Override
  @Transactional(rollbackFor = Exception.class)
  public int scanWakeableSessions(int maxSessions) {
    int effectiveLimit = maxSessions > 0 ? maxSessions : 100;
    LocalDateTime currentTime = now();
    List<String> sessionIds =
        mailboxItemMapper.selectWakeableMemberSessionIds(currentTime, effectiveLimit);
    if (sessionIds == null || sessionIds.isEmpty()) {
      return 0;
    }
    int woken = 0;
    for (String memberSessionId : sessionIds) {
      long readyCount = mailboxItemMapper.countReadyByMemberSession(memberSessionId);
      if (readyCount <= 0) {
        continue;
      }
      if (!appendMailboxReadyOutbox(memberSessionId, null, (int) readyCount, 5)) continue;
      mailboxItemMapper.markWake(memberSessionId, currentTime);
      woken++;
    }
    return woken;
  }

  @Override
  @Transactional(rollbackFor = Exception.class)
  public ReportAliveResultDto reconcileByReportAlive(
      String workerId, List<String> runningActivationIds) {
    if (isBlank(workerId)) {
      throw new BizException(CommonErrorCode.COMMON_4000, "workerId 不能为空");
    }
    LocalDateTime currentTime = now();
    Set<String> reportedRunning =
        runningActivationIds == null ? Collections.emptySet() : new HashSet<>(runningActivationIds);
    Set<String> toAbort = new LinkedHashSet<>();

    // 1. 校验 Worker 上报正在运行的 Activation：若租约过期/已易主或 Activation 已终态/取消，要求 Worker 中止（R17 / R20）
    for (String runningId : reportedRunning) {
      ActivationEntity act = activationMapper.selectById(runningId);
      if (act == null || MailboxDomainRules.isTerminalActivation(act.getStatus())) {
        toAbort.add(runningId);
        continue;
      }
      MailboxLeaseEntity lease =
          mailboxLeaseMapper.selectByMemberSessionId(act.getMemberSessionId());
      boolean leaseStillValidForThis =
          lease != null
              && workerId.equals(lease.getHolderWorkerId())
              && runningId.equals(lease.getActivationId())
              && lease.getExpiresAt() != null
              && !lease.getExpiresAt().isBefore(currentTime);
      if (!leaseStillValidForThis) {
        toAbort.add(runningId);
      }
    }

    // 2. 扫描该 Worker 账面在途但未出现在 runningActivationIds 中的 Activation（失联/缺失），执行故障回收（R20）
    List<ActivationEntity> inFlightOnWorker = activationMapper.selectInFlightByWorkerId(workerId);
    int count = recoverLost(inFlightOnWorker, reportedRunning, currentTime);
    return new ReportAliveResultDto(new ArrayList<>(toAbort), count);
  }

  @Transactional(rollbackFor = Exception.class)
  public int recoverExpired() {
    var instant = now();
    return recoverLost(activationMapper.lockExpired(instant), Set.of(), instant);
  }

  private int recoverLost(
      List<ActivationEntity> inFlightOnWorker,
      Set<String> reportedRunning,
      LocalDateTime currentTime) {
    int reconciledFailedCount = 0;
    for (ActivationEntity act : inFlightOnWorker) {
      if (reportedRunning.contains(act.getId())) {
        continue;
      }
      int updated =
          activationMapper.completeTurnCas(
              act.getId(),
              ActivationStatus.FAILED.name(),
              "worker_lost",
              YieldKind.NONE.name(),
              true,
              "WORKER_LOST",
              "Worker 未上报该执行或租约已过期，对账回收",
              act.getFinalMessageId(),
              act.getInputTokens(),
              act.getOutputTokens(),
              act.getActiveExecMs(),
              act.getWaitDurationMs() != null ? act.getWaitDurationMs() : 0L,
              currentTime,
              currentTime);
      if (updated == 0) {
        continue;
      }
      reconciledFailedCount++;

      // R18: 对账接管释放租约并 fencing_token + 1
      mailboxLeaseMapper.forceTakeoverLeaseAtomic(
          act.getMemberSessionId(), act.getId(), currentTime);

      // R21: 作废该 Activation 名下未决待办与权限决策
      approvalFacade.voidOpenTodosByActivation(act.getId(), "WORKER_LOST");
      agentFacade.voidOpenDecisionsByActivation(act.getId());

      // 待办按指数退避退回 READY
      List<MailboxItemEntity> items = mailboxItemMapper.selectByActivationId(act.getId());
      for (MailboxItemEntity item : items) {
        if (MailboxItemStatus.CLAIMED.name().equals(item.getStatus())) {
          int attempt = item.getAttempt() != null ? item.getAttempt() : 1;
          Duration backoff = MailboxDomainRules.calculateRetryBackoff(attempt);
          item.setStatus(MailboxItemStatus.READY.name());
          item.setActivationId(null);
          item.setAvailableAt(currentTime.plus(backoff));
          item.setResultNote("RECONCILED_WORKER_LOST");
          mailboxItemMapper.updateById(item);
        }
      }

      // R6: 读流式快照落 interrupted=true 消息并发 STREAM_ABORT
      String conversationId = resolveConversationId(act);
      Optional<StreamSnapshotDto> snapshotOpt = imFacade.getStreamSnapshot(act.getId());
      MessageDto interruptedMsg = null;
      if (snapshotOpt.isPresent()
          && !isBlank(snapshotOpt.get().accumulatedText())
          && !isBlank(conversationId)) {
        String partialText = snapshotOpt.get().accumulatedText();
        Map<String, Object> content = new LinkedHashMap<>();
        content.put("markdown", partialText);
        content.put(
            "participationMode", ParticipationMode.parse(act.getParticipationMode()).name());
        interruptedMsg =
            imFacade.sendMessage(
                new SendMessageCommand(
                    conversationId,
                    "interrupted:" + act.getId(),
                    act.getTeamMemberId(),
                    "AGENT",
                    "AGENT_OUTPUT",
                    "NORMAL",
                    content,
                    partialText,
                    List.of(),
                    null,
                    null,
                    "ACTIVATION",
                    act.getId(),
                    act.getChainDepth() != null ? act.getChainDepth() : 0,
                    act.getId(),
                    act.getDraftId(),
                    act.getAttempt() != null ? act.getAttempt() : 1,
                    true));
        activationMapper.updateFinalMessageId(act.getId(), interruptedMsg.id(), currentTime);
      }
      if (!isBlank(conversationId) && !isBlank(act.getDraftId())) {
        imFacade.publishStreamFrame(
            new StreamFrameCommand(
                MailboxDomainRules.FRAME_STREAM_ABORT,
                conversationId,
                act.getDraftId(),
                act.getId(),
                act.getTeamMemberId(),
                act.getAttempt() != null ? act.getAttempt() : 1,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                interruptedMsg != null,
                "WORKER_LOST",
                interruptedMsg));
      }
    }

    return reconciledFailedCount;
  }

  @Override
  public McpActiveActivationDto validateMcpSessionAndGetActiveActivation(String rawBearerToken) {
    if (isBlank(rawBearerToken)) {
      throw new BizException(TeamsErrorCode.MCP_4031, "缺少 MCP Bearer 凭证");
    }
    String rawToken = stripBearerPrefix(rawBearerToken);
    // 先尝试从当前凭证解析主体（传入 null 跳过 worker 匹配？不，SessionFacade 要求 expectedHolderWorkerId，我们先查活跃租约）
    // 为保证严格 R24，先校验凭证获取主体，再比对 mb_lease.holder_worker_id 与 credential_worker_id
    McpCredentialPrincipalDto principal = sessionFacade.validateMcpCredential(rawToken, null);
    if (principal == null) {
      throw new BizException(TeamsErrorCode.MCP_4031, "MCP 凭证无效");
    }
    MailboxLeaseEntity lease =
        mailboxLeaseMapper.selectByMemberSessionId(principal.memberSessionId());
    if (lease == null
        || isBlank(lease.getHolderWorkerId())
        || isBlank(lease.getActivationId())
        || !lease.getHolderWorkerId().equals(principal.workerId())) {
      throw new BizException(TeamsErrorCode.MCP_4031, "MCP 凭证持有者与当前租约持有者不一致或无有效租约");
    }
    // 二次强校验：将实际租约持有者传给 SessionFacade 做端到端核验
    sessionFacade.validateMcpCredential(rawToken, lease.getHolderWorkerId());

    ActivationEntity activation = activationMapper.selectById(lease.getActivationId());
    if (activation == null || MailboxDomainRules.isTerminalActivation(activation.getStatus())) {
      throw new BizException(TeamsErrorCode.MCP_4031, "当前成员会话无进行中的 Activation");
    }
    String conversationId = resolveConversationId(activation);
    return new McpActiveActivationDto(
        activation.getId(),
        activation.getMemberSessionId(),
        activation.getTeamSessionId(),
        principal.teamId(),
        principal.teamMemberId(),
        lease.getHolderWorkerId(),
        conversationId,
        activation.getTaskId(),
        activation.getChainDepth() != null ? activation.getChainDepth() : 0,
        ParticipationMode.parse(activation.getParticipationMode()).name());
  }

  // ============================================================================
  // 私有辅助方法
  // ============================================================================

  private ParticipationMode participation(List<MailboxItemEntity> items, String root) {
    var ceiling = ParticipationMode.AUTONOMOUS;
    var tasks = new java.util.HashSet<String>();
    if (!isBlank(root)) tasks.add(root);
    boolean specified = false;
    for (var item : items) {
      if (!isBlank(item.getTaskId())) tasks.add(item.getTaskId());
      if ("MESSAGE".equals(item.getTriggerRefType())) {
        var mode = imFacade.participationMode(item.getTriggerRefId());
        ceiling = ceiling.intersect(mode == null ? ParticipationMode.COLLABORATE : mode);
        specified = true;
      } else if ("STEER".equals(item.getTriggerType())
          || "PERMISSION_RESUME".equals(item.getTriggerType())) {
        var prior = activationMapper.selectById(item.getCausationId());
        ceiling =
            ceiling.intersect(
                prior == null
                    ? ParticipationMode.CONSULT
                    : ParticipationMode.parse(prior.getParticipationMode()));
        specified = true;
      } else if ("VERIFICATION_REQUESTED".equals(item.getTriggerType())) {
        ceiling = ceiling.intersect(ParticipationMode.REVIEW);
        specified = true;
      }
    }
    for (String id : tasks) {
      var mode =
          taskFacade
              .findTaskById(id)
              .map(t -> ParticipationMode.parse(t.participationMode()))
              .orElse(ParticipationMode.CONSULT);
      ceiling = ceiling.intersect(mode);
      specified = true;
    }
    return specified ? ceiling : ParticipationMode.COLLABORATE;
  }

  private void verifyFencingOrThrow(String activationId, long fencingToken) {
    if (isBlank(activationId)
        || mailboxLeaseMapper.countValidFencing(activationId, fencingToken) <= 0) {
      throw new BizException(TeamsErrorCode.MB_4091, "fencing token 校验失败，租约已失效");
    }
  }

  private void cascadeCancelForTaskSession(
      String teamId, String rootTaskId, String conversationId, String reason) {
    String effectiveReason = isBlank(reason) ? "TASK_PAUSED_OR_CANCELLED" : reason;
    List<TeamSessionDto> sessions =
        !isBlank(teamId) ? sessionFacade.listTeamSessions(teamId) : List.of();
    LocalDateTime currentTime = now();
    for (TeamSessionDto session : sessions) {
      boolean matchRoot = !isBlank(rootTaskId) && rootTaskId.equals(session.rootTaskId());
      boolean matchConv =
          !isBlank(conversationId) && conversationId.equals(session.conversationId());
      if (!matchRoot && !matchConv) {
        continue;
      }
      cancelSuspensions(session.id(), null, null, "TASK_PAUSED_OR_CANCELLED");
      mailboxItemMapper.cancelChainReadyByTeamSession(session.id(), effectiveReason, currentTime);
      List<ActivationEntity> inFlight =
          activationMapper.selectInFlightByTeamSessionId(session.id());
      for (ActivationEntity act : inFlight) {
        publishCancelControl(act, effectiveReason);
      }
    }
  }

  private void publishCancelControl(ActivationEntity activation, String reason) {
    if (activation == null || isBlank(activation.getWorkerId())) {
      return;
    }
    workerControlBus.publish(
        new ControlCommandDto(
            IdGenerator.nextId(),
            CMD_CANCEL_ACTIVATION,
            activation.getWorkerId(),
            activation.getId(),
            activation.getMemberSessionId(),
            reason,
            null,
            null,
            null,
            null));
  }

  private boolean appendMailboxReadyOutbox(
      String memberSessionId, String teamId, int readyCount, int topPriority) {
    var member = sessionFacade.findMemberSessionById(memberSessionId).orElse(null);
    if (member == null || !"ACTIVE".equals(member.status()) || isBlank(member.providerCode()))
      return false;
    if (isBlank(teamId)) {
      teamId =
          sessionFacade
              .findTeamSessionById(member.teamSessionId())
              .map(TeamSessionDto::teamId)
              .orElse(null);
      if (isBlank(teamId)) return false;
    }
    Map<String, Object> payload = new LinkedHashMap<>();
    payload.put("providerCode", member.providerCode());
    payload.put("memberSessionId", memberSessionId);
    payload.put("teamId", teamId);
    payload.put("readyCount", readyCount);
    payload.put("topPriority", topPriority);
    outboxService.append(
        TOPIC_MAILBOX,
        memberSessionId,
        EventEnvelope.of(EVENT_MAILBOX_READY, "MEMBER_SESSION", memberSessionId, payload));
    return true;
  }

  private String resolveTeamId(String teamSessionId, String taskId) {
    if (!isBlank(teamSessionId)) {
      String cached = teamSessionToTeamCache.get(teamSessionId);
      if (!isBlank(cached)) {
        return cached;
      }
    }
    if (!isBlank(taskId)) {
      Optional<TaskDto> taskOpt = taskFacade.findTaskById(taskId);
      if (taskOpt.isPresent() && !isBlank(taskOpt.get().teamId())) {
        if (!isBlank(teamSessionId)) {
          teamSessionToTeamCache.put(teamSessionId, taskOpt.get().teamId());
        }
        return taskOpt.get().teamId();
      }
    }
    return "";
  }

  private String resolveConversationId(ActivationEntity activation) {
    if (activation == null || isBlank(activation.getTeamId())) {
      return null;
    }
    return sessionFacade.listTeamSessions(activation.getTeamId()).stream()
        .filter(s -> s.id().equals(activation.getTeamSessionId()))
        .map(TeamSessionDto::conversationId)
        .findFirst()
        .orElse(null);
  }

  private String resolveRootTaskId(ActivationEntity activation) {
    if (activation == null || isBlank(activation.getTaskId())) {
      return null;
    }
    return taskFacade
        .findTaskById(activation.getTaskId())
        .map(TaskDto::rootId)
        .orElse(activation.getTaskId());
  }

  private int resolveMaxTeamConcurrency(String teamId, TeamSessionDto session) {
    GuardPolicyDto policy =
        session == null
            ? definitionFacade.getEffectiveGuardPolicy(teamId)
            : definitionFacade
                .versionForTeam(teamId, session.collabDefinitionVersionId())
                .guardPolicy();
    if (policy != null && policy.maxConcurrentTurnsPerTeam() > 0) {
      return policy.maxConcurrentTurnsPerTeam();
    }
    return defaultMaxTeamConcurrency;
  }

  private String resolveWorkspaceRootPath(String teamId, String taskId) {
    if (isBlank(teamId)) {
      return "";
    }
    try {
      WorkspaceDto ws =
          !isBlank(taskId)
              ? workspaceFacade.ensureTaskWorkspace(teamId, taskId, "system")
              : workspaceFacade.ensureTeamWorkspace(teamId, "system");
      return ws != null && ws.rootPath() != null ? ws.rootPath() : "";
    } catch (RuntimeException ex) {
      log.debug(
          "解析 Workspace 路径降级为空: teamId={}, taskId={}, err={}", teamId, taskId, ex.getMessage());
      return "";
    }
  }

  private String resolvePermissionApproverUserId(String teamId) {
    if (isBlank(teamId)) {
      return "system";
    }
    return orgFacade
        .findLeaderMember(teamId)
        .map(TeamMemberDto::userId)
        .filter(id -> !isBlank(id))
        .orElseGet(
            () ->
                orgFacade.listActiveMembers(teamId).stream()
                    .filter(m -> "HUMAN".equalsIgnoreCase(m.memberType()) && !isBlank(m.userId()))
                    .map(TeamMemberDto::userId)
                    .findFirst()
                    .orElse("system"));
  }

  private static String stripBearerPrefix(String raw) {
    String trimmed = raw.trim();
    if (trimmed.regionMatches(true, 0, "Bearer ", 0, 7)) {
      return trimmed.substring(7).trim();
    }
    return trimmed;
  }

  private LocalDateTime now() {
    return LocalDateTime.now(clock);
  }

  private static boolean isBlank(String value) {
    return value == null || value.isBlank();
  }

  private MailboxItemDto toMailboxItemDto(MailboxItemEntity e) {
    return new MailboxItemDto(
        e.getId(),
        e.getMemberSessionId(),
        e.getTeamMemberId(),
        e.getTeamSessionId(),
        e.getTriggerType(),
        e.getTriggerRefType(),
        e.getTriggerRefId(),
        e.getTaskId(),
        e.getPriority() != null ? e.getPriority() : 5,
        e.getDedupKey(),
        Boolean.TRUE.equals(e.getMergeable()),
        e.getCausationId(),
        e.getChainDepth() != null ? e.getChainDepth() : 0,
        e.getStatus(),
        e.getActivationId(),
        e.getAttempt() != null ? e.getAttempt() : 0,
        e.getAvailableAt(),
        e.getResultNote(),
        e.getCreateTime());
  }

  private ActivationDto toActivationDto(ActivationEntity e) {
    return new ActivationDto(
        e.getId(),
        e.getRequestId(),
        e.getMemberSessionId(),
        e.getTeamMemberId(),
        e.getTeamSessionId(),
        e.getTeamId(),
        e.getTaskId(),
        e.getProviderCode(),
        e.getProviderSessionId(),
        e.getFencingToken() != null ? e.getFencingToken() : 0L,
        e.getWorkerId(),
        e.getStatus(),
        e.getChainDepth() != null ? e.getChainDepth() : 0,
        e.getDraftId(),
        e.getAttempt() != null ? e.getAttempt() : 1,
        e.getStopReason(),
        e.getYieldKind(),
        e.getRetryable(),
        e.getErrorCode(),
        e.getErrorMessage(),
        e.getFinalMessageId(),
        e.getInputTokens(),
        e.getOutputTokens(),
        e.getActiveExecMs(),
        e.getWaitDurationMs() != null ? e.getWaitDurationMs() : 0L,
        e.getClaimedAt(),
        e.getStartedAt(),
        e.getEndedAt(),
        e.getStatusSeq() != null ? e.getStatusSeq() : 0);
  }
}
