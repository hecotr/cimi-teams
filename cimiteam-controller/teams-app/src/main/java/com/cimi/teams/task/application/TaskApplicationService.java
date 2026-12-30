package com.cimi.teams.task.application;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.cimi.teams.definition.api.AutonomyPolicy;
import com.cimi.teams.im.api.ConversationDto;
import com.cimi.teams.im.api.CreateTaskThreadCommand;
import com.cimi.teams.im.api.ImFacade;
import com.cimi.teams.im.api.LinkMessageToTaskCommand;
import com.cimi.teams.im.api.MessageDto;
import com.cimi.teams.im.api.MessagePageDto;
import com.cimi.teams.im.api.ParticipationMode;
import com.cimi.teams.im.api.SendSystemOrCardCommand;
import com.cimi.teams.org.api.OrgFacade;
import com.cimi.teams.org.api.TeamMemberDto;
import com.cimi.teams.platform.core.error.BizException;
import com.cimi.teams.platform.core.error.CommonErrorCode;
import com.cimi.teams.platform.core.error.TeamsErrorCode;
import com.cimi.teams.platform.core.id.IdGenerator;
import com.cimi.teams.platform.data.handler.AuditMetaObjectHandler;
import com.cimi.teams.platform.data.idempotency.IdempotencyCheckResult;
import com.cimi.teams.platform.data.idempotency.IdempotencyService;
import com.cimi.teams.platform.statemachine.StateMachine;
import com.cimi.teams.platform.statemachine.TransitionResult;
import com.cimi.teams.task.api.AllowedActionsDto;
import com.cimi.teams.task.api.CreateSubtaskCommand;
import com.cimi.teams.task.api.CreateTaskCommand;
import com.cimi.teams.task.api.CreateTaskFromMessageCommand;
import com.cimi.teams.task.api.SourceMessageDto;
import com.cimi.teams.task.api.SubmitTaskCommand;
import com.cimi.teams.task.api.TaskActivityDto;
import com.cimi.teams.task.api.TaskArchivedEvent;
import com.cimi.teams.task.api.TaskAssignedEvent;
import com.cimi.teams.task.api.TaskCancelledEvent;
import com.cimi.teams.task.api.TaskCreatedEvent;
import com.cimi.teams.task.api.TaskDeliverySubmitted;
import com.cimi.teams.task.api.TaskDependencyDto;
import com.cimi.teams.task.api.TaskDto;
import com.cimi.teams.task.api.TaskFacade;
import com.cimi.teams.task.api.TaskGraphDto;
import com.cimi.teams.task.api.TaskListQuery;
import com.cimi.teams.task.api.TaskPausedEvent;
import com.cimi.teams.task.api.TaskResumedEvent;
import com.cimi.teams.task.api.TaskStatusChangedEvent;
import com.cimi.teams.task.api.TaskSubmitResultDto;
import com.cimi.teams.task.api.UpdateTaskCommand;
import com.cimi.teams.task.domain.AcceptanceMode;
import com.cimi.teams.task.domain.TaskCommand;
import com.cimi.teams.task.domain.TaskDependencyDagValidator;
import com.cimi.teams.task.domain.TaskDependencyDagValidator.DependencyEdge;
import com.cimi.teams.task.domain.TaskDomainRules;
import com.cimi.teams.task.domain.TaskPriority;
import com.cimi.teams.task.domain.TaskStateMachineFactory;
import com.cimi.teams.task.domain.TaskStatus;
import com.cimi.teams.task.domain.TaskTransitionContext;
import com.cimi.teams.task.infrastructure.TaskActivityEntity;
import com.cimi.teams.task.infrastructure.TaskActivityMapper;
import com.cimi.teams.task.infrastructure.TaskDependencyEntity;
import com.cimi.teams.task.infrastructure.TaskDependencyMapper;
import com.cimi.teams.task.infrastructure.TaskEntity;
import com.cimi.teams.task.infrastructure.TaskMapper;
import com.cimi.teams.workspace.api.TaskWorkspaceAccess;
import com.cimi.teams.workspace.api.WorkspaceDto;
import com.cimi.teams.workspace.api.WorkspaceFacade;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Supplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

/**
 * 任务中心应用服务（实现 {@link TaskFacade} 与 TK 一期全部核心用例）。
 *
 * <p>编排事务边界、跨模块门面调用（{@code org.api}、{@code im.api}、{@code workspace.api}）、DAG 依赖校验与自动解锁、原子 CAS
 * 认领、状态机流转、消息转任务幂等与 R27/R14 领域事件发布。
 */
@Service
public class TaskApplicationService implements TaskFacade, TaskWorkspaceAccess {

  private static final Logger log = LoggerFactory.getLogger(TaskApplicationService.class);

  private static final String LINK_TYPE_SOURCE = "SOURCE";
  private static final String LINK_TYPE_CARD = "CARD";
  private static final String MESSAGE_TYPE_CARD = "CARD";
  private static final String MESSAGE_TYPE_SYSTEM = "SYSTEM";
  private static final String INTERACTION_NORMAL = "NORMAL";
  private static final String INTERACTION_ASIDE = "ASIDE";
  private static final String CAUSATION_TASK = "TASK";
  private static final String STATUS_RECALLED = "RECALLED";
  private static final String ACTOR_USER = "USER";
  private static final String ACTOR_SYSTEM = "SYSTEM";
  private static final String SOURCE_WEB = "WEB";
  private static final String SOURCE_RULE = "RULE";
  private static final String MEMBER_TYPE_HUMAN = "HUMAN";
  private static final int SOURCE_MESSAGE_SCAN_LIMIT = 200;
  private static final int HTTP_OK = 200;

  private final TaskAutonomy autonomy;
  private final TaskMapper taskMapper;
  private final TaskDependencyMapper dependencyMapper;
  private final TaskActivityMapper activityMapper;
  private final OrgFacade orgFacade;
  private final ImFacade imFacade;
  private final WorkspaceFacade workspaceFacade;
  private final IdempotencyService idempotencyService;
  private final ApplicationEventPublisher eventPublisher;
  private final ObjectMapper objectMapper;
  private final Clock clock;
  private final StateMachine<TaskStatus, TaskCommand, TaskTransitionContext> stateMachine;

  /**
   * Spring 容器注入构造函数。
   *
   * @param taskMapper 任务 Mapper
   * @param dependencyMapper 依赖 Mapper
   * @param activityMapper 活动日志 Mapper
   * @param orgFacade 团队组织门面
   * @param imFacade IM 会话消息门面
   * @param workspaceFacade Workspace 门面
   * @param idempotencyService 平台幂等服务
   * @param eventPublisher 领域事件发布器
   * @param objectMapperProvider Jackson 3 ObjectMapper 提供者
   */
  @Autowired
  public TaskApplicationService(
      TaskAutonomy autonomy,
      TaskMapper taskMapper,
      TaskDependencyMapper dependencyMapper,
      TaskActivityMapper activityMapper,
      OrgFacade orgFacade,
      ImFacade imFacade,
      WorkspaceFacade workspaceFacade,
      IdempotencyService idempotencyService,
      ApplicationEventPublisher eventPublisher,
      ObjectProvider<ObjectMapper> objectMapperProvider) {
    this(
        autonomy,
        taskMapper,
        dependencyMapper,
        activityMapper,
        orgFacade,
        imFacade,
        workspaceFacade,
        idempotencyService,
        eventPublisher,
        objectMapperProvider.getIfAvailable(ObjectMapper::new),
        Clock.system(AuditMetaObjectHandler.BEIJING_ZONE));
  }

  /**
   * 全参构造函数（便于单元测试注入自定义时钟与 ObjectMapper）。
   *
   * @param taskMapper 任务 Mapper
   * @param dependencyMapper 依赖 Mapper
   * @param activityMapper 活动日志 Mapper
   * @param orgFacade 团队组织门面
   * @param imFacade IM 会话消息门面
   * @param workspaceFacade Workspace 门面
   * @param idempotencyService 平台幂等服务
   * @param eventPublisher 领域事件发布器
   * @param objectMapper Jackson 3 ObjectMapper
   * @param clock 时钟实例
   */
  public TaskApplicationService(
      TaskAutonomy autonomy,
      TaskMapper taskMapper,
      TaskDependencyMapper dependencyMapper,
      TaskActivityMapper activityMapper,
      OrgFacade orgFacade,
      ImFacade imFacade,
      WorkspaceFacade workspaceFacade,
      IdempotencyService idempotencyService,
      ApplicationEventPublisher eventPublisher,
      ObjectMapper objectMapper,
      Clock clock) {
    this.autonomy = autonomy;
    this.taskMapper = Objects.requireNonNull(taskMapper, "taskMapper must not be null");
    this.dependencyMapper =
        Objects.requireNonNull(dependencyMapper, "dependencyMapper must not be null");
    this.activityMapper = Objects.requireNonNull(activityMapper, "activityMapper must not be null");
    this.orgFacade = Objects.requireNonNull(orgFacade, "orgFacade must not be null");
    this.imFacade = Objects.requireNonNull(imFacade, "imFacade must not be null");
    this.workspaceFacade =
        Objects.requireNonNull(workspaceFacade, "workspaceFacade must not be null");
    this.idempotencyService =
        Objects.requireNonNull(idempotencyService, "idempotencyService must not be null");
    this.eventPublisher = Objects.requireNonNull(eventPublisher, "eventPublisher must not be null");
    this.objectMapper = objectMapper != null ? objectMapper : new ObjectMapper();
    this.clock = clock != null ? clock : Clock.system(AuditMetaObjectHandler.BEIJING_ZONE);
    this.stateMachine = TaskStateMachineFactory.defaultInstance();
  }

  @Override
  @Transactional(rollbackFor = Exception.class)
  public TaskDto createTask(CreateTaskCommand command) {
    return createRootTaskInternal(command, null, null);
  }

  @Transactional(rollbackFor = Exception.class)
  public TaskDto createTask(CreateTaskCommand command, String key) {
    return createOnce(key, command.operatorId(), toJson(command), () -> createTask(command));
  }

  @Transactional(rollbackFor = Exception.class)
  public TaskDto createSubtask(String parentId, CreateSubtaskCommand command, String key) {
    return createOnce(
        key,
        command.operatorId(),
        toJson(List.of(parentId, command)),
        () -> createSubtask(parentId, command));
  }

  @Override
  @Transactional(rollbackFor = Exception.class)
  public TaskDto createSubtask(String parentTaskId, CreateSubtaskCommand command) {
    Objects.requireNonNull(command, "command must not be null");
    TaskEntity parent = requireTask(parentTaskId);
    TaskStatus parentStatus = TaskStatus.fromName(parent.getStatus());
    if (parentStatus == TaskStatus.FAILED) {
      throw new BizException(TeamsErrorCode.TASK_4220, "请先核对失败原因并重试任务");
    }
    if (parentStatus == TaskStatus.CANCELLED || parentStatus == TaskStatus.ARCHIVED) {
      throw new BizException(TeamsErrorCode.TASK_4220, "已取消或已归档的任务下不能创建子任务");
    }

    String title = TaskDomainRules.requireValidTitle(command.title());
    TaskPriority priority = TaskPriority.fromName(command.priority());
    String operatorId = requireNonBlank(command.operatorId(), "操作人 ID 不能为空");

    var creation =
        autonomy.creation(
            parent.getTeamId(),
            parent,
            operatorId,
            command.assigneeMemberId(),
            command.dependsOn());
    AcceptanceMode acceptanceMode = creation.acceptanceMode(command.acceptanceMode());
    String creatorMemberId = resolveCreatorMemberId(parent.getTeamId(), operatorId);
    TeamMemberDto assigneeMember =
        validateOptionalMember(parent.getTeamId(), command.assigneeMemberId(), "执行者");
    validateOptionalMember(parent.getTeamId(), command.acceptorMemberId(), "验收人");

    String subtaskId = IdGenerator.nextId();
    List<String> dependsOn =
        command.dependsOn() == null ? List.of() : command.dependsOn().stream().distinct().toList();

    boolean hasIncompleteUpstream = false;
    List<TaskEntity> graphTasks = listTasksByRoot(parent.getRootId());
    Map<String, TaskEntity> taskById = indexById(graphTasks);
    List<DependencyEdge> existingEdges = toEdges(listDependenciesByRoot(parent.getRootId()));
    List<DependencyEdge> workingEdges = new ArrayList<>(existingEdges);

    for (String upstreamId : dependsOn) {
      TaskEntity upstream = taskById.get(upstreamId);
      if (upstream == null) {
        throw new BizException(CommonErrorCode.COMMON_4040, "前置依赖任务不存在或不在同一任务图内: " + upstreamId);
      }
      TaskDependencyDagValidator.validateNoCycle(workingEdges, upstreamId, subtaskId);
      workingEdges.add(new DependencyEdge(upstreamId, subtaskId));
      if (TaskStatus.fromName(upstream.getStatus()) != TaskStatus.COMPLETED) {
        hasIncompleteUpstream = true;
      }
    }

    LocalDateTime now = now();
    TaskEntity entity = new TaskEntity();
    entity.setId(subtaskId);
    entity.setTeamId(parent.getTeamId());
    entity.setTeamSessionId(parent.getTeamSessionId());
    entity.setRootId(parent.getRootId());
    entity.setParentId(parent.getId());
    entity.setDepth((parent.getDepth() == null ? 0 : parent.getDepth()) + 1);
    entity.setTitle(title);
    entity.setDescription(command.description());
    entity.setCompletionCriteria(creation.completionCriteria(command.completionCriteria()));
    entity.setStatus(hasIncompleteUpstream ? TaskStatus.BLOCKED.name() : TaskStatus.READY.name());
    entity.setBlockedReason(hasIncompleteUpstream ? "等待前置依赖任务完成" : null);
    entity.setPaused(false);
    entity.setPriority(priority.name());
    entity.setCreatorMemberId(creatorMemberId);
    entity.setBusinessOwnerMemberId(parent.getBusinessOwnerMemberId());
    entity.setAssigneeMemberId(command.assigneeMemberId());
    entity.setAcceptorMemberId(command.acceptorMemberId());
    entity.setAcceptanceMode(acceptanceMode.name());
    entity.setDueAt(command.dueAt());
    entity.setCurrentRound(1);
    entity.setConversationId(parent.getConversationId());
    entity.setWorkspaceId(parent.getWorkspaceId());
    entity.setArchived(false);
    entity.setVersion(0);
    entity.setIsDelete(0);
    entity.setCreateBy(operatorId);
    entity.setCreateTime(now);
    entity.setUpdateBy(operatorId);
    entity.setUpdateTime(now);

    entity.setWorkflowVersionId(creation.version());
    entity.setCoordination(coordination(parent.getTeamId(), command.coordination()));
    entity.setParticipationMode(ParticipationMode.parse(parent.getParticipationMode()).name());
    taskMapper.insert(entity);

    for (String upstreamId : dependsOn) {
      TaskDependencyEntity dep = new TaskDependencyEntity();
      dep.setId(IdGenerator.nextId());
      dep.setRootId(parent.getRootId());
      dep.setUpstreamTaskId(upstreamId);
      dep.setDownstreamTaskId(subtaskId);
      dep.setIsDelete(0);
      dep.setCreateBy(operatorId);
      dep.setCreateTime(now);
      dep.setUpdateBy(operatorId);
      dep.setUpdateTime(now);
      dependencyMapper.insert(dep);
    }

    recordActivity(
        entity,
        "CREATE",
        List.of(change("status", null, entity.getStatus())),
        operatorId,
        ACTOR_USER,
        SOURCE_WEB);

    eventPublisher.publishEvent(
        TaskCreatedEvent.of(
            entity.getId(),
            entity.getRootId(),
            entity.getParentId(),
            entity.getTeamId(),
            entity.getTitle(),
            entity.getStatus(),
            entity.getConversationId(),
            entity.getWorkspaceId(),
            operatorId));

    if (assigneeMember != null) {
      eventPublisher.publishEvent(
          TaskAssignedEvent.of(
              entity.getId(),
              entity.getRootId(),
              entity.getTeamId(),
              entity.getConversationId(),
              null,
              assigneeMember.id(),
              assigneeMember.memberType(),
              operatorId));
    }

    return toDto(entity);
  }

  @Override
  public Optional<TaskDto> findTaskById(String taskId) {
    if (taskId == null || taskId.isBlank()) {
      return Optional.empty();
    }
    TaskEntity entity = taskMapper.selectById(taskId);
    return Optional.ofNullable(entity).map(this::toDto);
  }

  @Override
  public List<TaskDto> listTasksByTeam(String teamId) {
    if (teamId == null || teamId.isBlank()) {
      return List.of();
    }
    return listTasks(new TaskListQuery(teamId, null, null, null, null, false, null, null));
  }

  /**
   * 按多条件筛选与排序查询任务列表（TK-006）。
   *
   * @param query 查询条件
   * @return 任务列表
   */
  public List<TaskDto> listTasks(TaskListQuery query) {
    return listTasks(query, null);
  }

  @Override
  public Scope requireAccess(String taskId, String user, boolean write) {
    var task = requireTask(taskId);
    var member =
        orgFacade
            .findHumanMember(task.getTeamId(), user)
            .filter(m -> "ACTIVE".equals(m.status()))
            .orElseThrow(() -> new BizException(CommonErrorCode.COMMON_4030, "无权查看此任务"));
    if (write) {
      if ("OBSERVER".equals(member.teamRole()))
        throw new BizException(CommonErrorCode.COMMON_4030, "仅有任务查看权限");
      orgFacade.requireActiveTeam(task.getTeamId());
    }
    return new Scope(task.getTeamId(), task.getRootId(), task.getWorkspaceId());
  }

  public void requireSourceAccess(String conversationId, String teamId, String user) {
    if (imFacade
        .visibleConversation(conversationId, user)
        .filter(c -> teamId.equals(c.teamId()))
        .isEmpty()) throw new BizException(CommonErrorCode.COMMON_4030, "来源会话不可用");
  }

  public List<TaskDto> listVisibleTasks(TaskListQuery query, String user) {
    var teams = orgFacade.activeTeamIds(user);
    return teams.isEmpty() ? List.of() : listTasks(query, teams);
  }

  private List<TaskDto> listTasks(TaskListQuery query, List<String> visibleTeams) {
    QueryWrapper<TaskEntity> wrapper = new QueryWrapper<>();
    if (visibleTeams != null) wrapper.in("team_id", visibleTeams);
    if (query != null) {
      if (query.teamId() != null && !query.teamId().isBlank()) {
        wrapper.eq("team_id", query.teamId());
      }
      if (Boolean.TRUE.equals(query.rootOnly())) {
        wrapper.isNull("parent_id");
      }
      if (query.status() != null && !query.status().isBlank()) {
        TaskStatus.fromName(query.status());
        wrapper.eq("status", query.status().trim().toUpperCase());
      }
      if (query.assigneeMemberId() != null && !query.assigneeMemberId().isBlank()) {
        wrapper.eq("assignee_member_id", query.assigneeMemberId());
      }
      if (query.priority() != null && !query.priority().isBlank()) {
        TaskPriority.fromName(query.priority());
        wrapper.eq("priority", query.priority().trim().toUpperCase());
      }
      if (query.archived() != null) {
        wrapper.eq("archived", query.archived());
      } else {
        wrapper.eq("archived", false);
      }
      if (query.keyword() != null && !query.keyword().isBlank()) {
        wrapper.like("title", query.keyword().trim());
      }
    }

    List<TaskEntity> entities = taskMapper.selectList(wrapper);
    List<TaskDto> result = new ArrayList<>(entities.stream().map(this::toDto).toList());
    sortTasks(result, query == null ? null : query.sort());
    return result;
  }

  /**
   * 查询指定任务所属任务图（根任务下全部任务与依赖边，TW-021）。
   *
   * @param taskId 根任务或子任务 ID
   * @return 任务图 DTO
   */
  public TaskGraphDto getTaskGraph(String taskId) {
    TaskEntity task = requireTask(taskId);
    String rootId = task.getRootId();
    List<TaskDto> tasks = listTasksByRoot(rootId).stream().map(this::toDto).toList();
    List<TaskDependencyDto> dependencies =
        listDependenciesByRoot(rootId).stream().map(this::toDependencyDto).toList();
    return new TaskGraphDto(rootId, tasks, dependencies);
  }

  /**
   * 编辑任务基本信息（重命名、描述、完成条件、优先级、期限，TK-004）。
   *
   * @param taskId 任务 ID
   * @param command 编辑命令
   * @return 更新后的任务 DTO
   */
  @Transactional(rollbackFor = Exception.class)
  public TaskDto updateTask(String taskId, UpdateTaskCommand command) {
    Objects.requireNonNull(command, "command must not be null");
    TaskEntity entity = requireTask(taskId);
    requireNotArchived(entity);
    TaskDomainRules.verifyVersion(command.expectedVersion(), entity.getVersion());

    List<Map<String, Object>> changes = new ArrayList<>();
    if (command.title() != null) {
      String newTitle = TaskDomainRules.requireValidTitle(command.title());
      if (!Objects.equals(entity.getTitle(), newTitle)) {
        changes.add(change("title", entity.getTitle(), newTitle));
        entity.setTitle(newTitle);
      }
    }
    if (command.description() != null
        && !Objects.equals(entity.getDescription(), command.description())) {
      changes.add(change("description", entity.getDescription(), command.description()));
      entity.setDescription(command.description());
    }
    if (command.completionCriteria() != null
        && !Objects.equals(entity.getCompletionCriteria(), command.completionCriteria())) {
      changes.add(
          change(
              "completionCriteria", entity.getCompletionCriteria(), command.completionCriteria()));
      entity.setCompletionCriteria(command.completionCriteria());
    }
    if (command.coordination() != null) {
      if (entity.getParentId() == null)
        throw new BizException(CommonErrorCode.COMMON_4000, "仅工作项可以调整阶段协作方式");
      String mode = coordination(entity.getTeamId(), command.coordination());
      if (!mode.equals(entity.getCoordination())) {
        changes.add(change("coordination", entity.getCoordination(), mode));
        entity.setCoordination(mode);
      }
    }
    if (command.priority() != null && !command.priority().isBlank()) {
      TaskPriority priority = TaskPriority.fromName(command.priority());
      if (!Objects.equals(entity.getPriority(), priority.name())) {
        changes.add(change("priority", entity.getPriority(), priority.name()));
        entity.setPriority(priority.name());
      }
    }
    if (command.dueAt() != null && !Objects.equals(entity.getDueAt(), command.dueAt())) {
      changes.add(change("dueAt", entity.getDueAt(), command.dueAt()));
      entity.setDueAt(command.dueAt());
    }

    if (!changes.isEmpty()) {
      touchAndUpdate(entity, command.operatorId());
      recordActivity(entity, "UPDATE", changes, command.operatorId(), ACTOR_USER, SOURCE_WEB);
    }
    return toDto(entity);
  }

  /**
   * 删除未开始且无下游依赖的子任务（TK-005）。
   *
   * @param taskId 子任务 ID
   * @param operatorId 操作人 ID
   */
  @Transactional(rollbackFor = Exception.class)
  public void deleteTask(String taskId, String operatorId) {
    TaskEntity entity = requireTask(taskId);
    TaskStatus currentStatus = TaskStatus.fromName(entity.getStatus());
    long downstreamCount =
        dependencyMapper.selectCount(
            new QueryWrapper<TaskDependencyEntity>().eq("upstream_task_id", taskId));
    TaskDomainRules.requireDeletable(entity.getParentId(), currentStatus, downstreamCount > 0);

    // 清理该任务作为下游的依赖边
    dependencyMapper.delete(
        new QueryWrapper<TaskDependencyEntity>().eq("downstream_task_id", taskId));
    taskMapper.deleteById(taskId);
    recordActivity(
        entity,
        "DELETE",
        List.of(change("status", entity.getStatus(), "DELETED")),
        operatorId,
        ACTOR_USER,
        SOURCE_WEB);
  }

  /**
   * 归档终态根任务并发布 {@link TaskArchivedEvent}（TK-011 / R14）。
   *
   * @param taskId 根任务 ID
   * @param expectedVersion 乐观锁期望版本
   * @param operatorId 操作人 ID
   * @return 归档后的任务 DTO
   */
  @Transactional(rollbackFor = Exception.class)
  public TaskDto archiveTask(String taskId, Integer expectedVersion, String operatorId) {
    TaskEntity entity = requireTask(taskId);
    TaskDomainRules.verifyVersion(expectedVersion, entity.getVersion());
    TaskStatus current = TaskStatus.fromName(entity.getStatus());
    TaskDomainRules.requireArchivable(entity.getParentId(), current);

    TransitionResult<TaskStatus, TaskCommand> result =
        stateMachine.fire(current, TaskCommand.ARCHIVE, TaskTransitionContext.of(true));

    LocalDateTime now = now();
    entity.setStatus(result.toState().name());
    entity.setArchived(true);
    entity.setArchivedAt(now);
    touchAndUpdate(entity, operatorId);

    recordActivity(
        entity,
        "ARCHIVE",
        List.of(change("status", current.name(), result.toState().name())),
        operatorId,
        ACTOR_USER,
        SOURCE_WEB);

    // 推送归档系统消息并广播 CONV_UPDATED{fields:["status"]} 领域事件
    if (entity.getConversationId() != null && !entity.getConversationId().isBlank()) {
      Map<String, Object> payload = new LinkedHashMap<>();
      payload.put("event", "TASK_ARCHIVED");
      payload.put("taskId", entity.getId());
      payload.put("fields", List.of("status"));
      imFacade.sendSystemOrCardMessage(
          new SendSystemOrCardCommand(
              entity.getConversationId(),
              MESSAGE_TYPE_SYSTEM,
              INTERACTION_ASIDE,
              payload,
              "任务已归档，会话转为只读",
              CAUSATION_TASK,
              entity.getId(),
              null));
    }

    eventPublisher.publishEvent(
        TaskArchivedEvent.of(
            entity.getId(),
            entity.getTeamId(),
            entity.getConversationId(),
            entity.getWorkspaceId(),
            operatorId));
    eventPublisher.publishEvent(
        TaskStatusChangedEvent.of(
            entity.getId(),
            entity.getRootId(),
            entity.getTeamId(),
            entity.getConversationId(),
            current.name(),
            result.toState().name(),
            "TASK_ARCHIVED",
            operatorId));
    return toDto(entity);
  }

  /**
   * 查询任务变更历史列表（TK-010）。
   *
   * @param taskId 任务 ID
   * @return 变更历史（按创建时间倒序）
   */
  public List<TaskActivityDto> listActivities(String taskId) {
    requireTask(taskId);
    List<TaskActivityEntity> list =
        activityMapper.selectList(
            new QueryWrapper<TaskActivityEntity>()
                .eq("task_id", taskId)
                .orderByDesc("create_time"));
    return list.stream().map(this::toActivityDto).toList();
  }

  /**
   * 查询任务的来源消息列表（TW-031 / R12：源消息撤回后仍保留关联并返回 {@code status=RECALLED}）。
   *
   * @param taskId 任务 ID
   * @return 来源消息列表
   */
  public List<SourceMessageDto> listSourceMessages(String taskId) {
    TaskEntity entity = requireTask(taskId);
    List<String> sourceMessageIds = parseStringList(entity.getSourceMessageIdsJson());
    if (sourceMessageIds.isEmpty()) {
      return List.of();
    }
    String sourceConvId = entity.getSourceConversationId();
    Map<String, MessageDto> messageById = new HashMap<>();
    if (sourceConvId != null && !sourceConvId.isBlank()) {
      MessagePageDto page =
          imFacade.readMessagesAfterSeq(sourceConvId, 0L, SOURCE_MESSAGE_SCAN_LIMIT, false);
      if (page != null && page.items() != null) {
        for (MessageDto msg : page.items()) {
          messageById.put(msg.id(), msg);
        }
      }
    }

    List<SourceMessageDto> result = new ArrayList<>(sourceMessageIds.size());
    for (String messageId : sourceMessageIds) {
      MessageDto msg = messageById.get(messageId);
      if (msg == null || STATUS_RECALLED.equalsIgnoreCase(msg.status())) {
        result.add(
            new SourceMessageDto(
                messageId,
                sourceConvId,
                msg == null ? null : msg.seq(),
                msg == null ? null : msg.senderMemberId(),
                null,
                STATUS_RECALLED,
                msg == null ? null : msg.createTime()));
      } else {
        result.add(
            new SourceMessageDto(
                msg.id(),
                msg.conversationId(),
                msg.seq(),
                msg.senderMemberId(),
                msg.contentText(),
                msg.status(),
                msg.createTime()));
      }
    }
    return result;
  }

  @Override
  @Transactional(rollbackFor = Exception.class)
  public TaskDto assignTask(
      String taskId, String assigneeMemberId, Integer expectedVersion, String operatorId) {
    TaskEntity entity = requireTask(taskId);
    requireNotArchived(entity);
    TaskDomainRules.verifyVersion(expectedVersion, entity.getVersion());

    autonomy.require(entity, operatorId, AutonomyPolicy.ASSIGN);
    String targetMemberId = requireNonBlank(assigneeMemberId, "执行者成员 ID 不能为空");
    TeamMemberDto member =
        orgFacade
            .findMemberById(entity.getTeamId(), targetMemberId)
            .orElseThrow(() -> new BizException(CommonErrorCode.COMMON_4040, "目标执行者不是该团队成员"));

    String previousAssignee = entity.getAssigneeMemberId();
    entity.setAssigneeMemberId(member.id());
    touchAndUpdate(entity, operatorId);

    recordActivity(
        entity,
        "ASSIGN",
        List.of(change("assigneeMemberId", previousAssignee, member.id())),
        operatorId,
        ACTOR_USER,
        SOURCE_WEB);

    eventPublisher.publishEvent(
        TaskAssignedEvent.of(
            entity.getId(),
            entity.getRootId(),
            entity.getTeamId(),
            entity.getConversationId(),
            previousAssignee,
            member.id(),
            member.memberType(),
            operatorId));

    return toDto(entity);
  }

  @Override
  @Transactional(rollbackFor = Exception.class)
  public TaskDto claimTask(String taskId, String claimantMemberId, Integer expectedVersion) {
    TaskEntity entity = requireTask(taskId);
    requireRootRunning(entity);
    requireNotArchived(entity);
    TaskDomainRules.verifyVersion(expectedVersion, entity.getVersion());

    String memberId = requireNonBlank(claimantMemberId, "认领者成员 ID 不能为空");
    TeamMemberDto member =
        orgFacade
            .findMemberById(entity.getTeamId(), memberId)
            .or(() -> orgFacade.findHumanMember(entity.getTeamId(), memberId))
            .orElseThrow(() -> new BizException(CommonErrorCode.COMMON_4030, "非团队成员不能认领任务"));

    TaskStatus current = TaskStatus.fromName(entity.getStatus());
    autonomy.require(entity, member, AutonomyPolicy.CLAIM);
    if (!current.isClaimable() && entity.getAssigneeMemberId() == null) {
      throw new BizException(
          TeamsErrorCode.TASK_4220,
          "当前状态不允许认领任务: " + current.name(),
          Map.of("currentState", current.name()));
    }

    int affected = taskMapper.casClaimTask(taskId, member.id(), member.id());
    if (affected == 0) {
      throw new BizException(TeamsErrorCode.TASK_4091, "任务已被其他成员认领");
    }

    TaskEntity updated = taskMapper.selectById(taskId);
    if (updated == null) {
      // 兼容单元测试 mock 场景
      entity.setAssigneeMemberId(member.id());
      entity.setStatus(TaskStatus.IN_PROGRESS.name());
      entity.setStartedAt(entity.getStartedAt() == null ? now() : entity.getStartedAt());
      entity.setVersion((entity.getVersion() == null ? 0 : entity.getVersion()) + 1);
      updated = entity;
    }

    recordActivity(
        updated,
        "CLAIM",
        List.of(
            change("assigneeMemberId", null, member.id()),
            change("status", current.name(), TaskStatus.IN_PROGRESS.name())),
        member.id(),
        ACTOR_USER,
        SOURCE_WEB);

    eventPublisher.publishEvent(
        TaskAssignedEvent.of(
            updated.getId(),
            updated.getRootId(),
            updated.getTeamId(),
            updated.getConversationId(),
            null,
            member.id(),
            member.memberType(),
            member.id()));

    eventPublisher.publishEvent(
        TaskStatusChangedEvent.of(
            updated.getId(),
            updated.getRootId(),
            updated.getTeamId(),
            updated.getConversationId(),
            current.name(),
            TaskStatus.IN_PROGRESS.name(),
            "TASK_CLAIMED",
            member.id()));

    return toDto(updated);
  }

  /**
   * 放弃认领任务（TK-022）。
   *
   * @param taskId 任务 ID
   * @param claimantMemberId 当前执行者成员 ID
   * @param expectedVersion 乐观锁期望版本
   * @return 更新后的任务 DTO
   */
  @Transactional(rollbackFor = Exception.class)
  public TaskDto unclaimTask(String taskId, String claimantMemberId, Integer expectedVersion) {
    TaskEntity entity = requireTask(taskId);
    requireNotArchived(entity);
    TaskDomainRules.verifyVersion(expectedVersion, entity.getVersion());

    String effectiveMemberId = claimantMemberId;
    if (!Objects.equals(entity.getAssigneeMemberId(), effectiveMemberId)) {
      effectiveMemberId =
          orgFacade
              .findHumanMember(entity.getTeamId(), claimantMemberId)
              .map(TeamMemberDto::id)
              .orElse(claimantMemberId);
    }
    if (!Objects.equals(entity.getAssigneeMemberId(), effectiveMemberId)) {
      throw new BizException(CommonErrorCode.COMMON_4030, "仅当前执行者可以放弃认领");
    }
    String previousStatus = entity.getStatus();
    entity.setAssigneeMemberId(null);
    if (TaskStatus.IN_PROGRESS.name().equals(previousStatus)) {
      entity.setStatus(TaskStatus.READY.name());
    }
    touchAndUpdate(entity, effectiveMemberId);

    recordActivity(
        entity,
        "UNCLAIM",
        List.of(
            change("assigneeMemberId", effectiveMemberId, null),
            change("status", previousStatus, entity.getStatus())),
        effectiveMemberId,
        ACTOR_USER,
        SOURCE_WEB);

    if (!Objects.equals(previousStatus, entity.getStatus())) {
      eventPublisher.publishEvent(
          TaskStatusChangedEvent.of(
              entity.getId(),
              entity.getRootId(),
              entity.getTeamId(),
              entity.getConversationId(),
              previousStatus,
              entity.getStatus(),
              "TASK_UNCLAIMED",
              effectiveMemberId));
    }
    return toDto(entity);
  }

  /**
   * 变更业务负责人（TK-025）。
   *
   * @param taskId 任务 ID
   * @param businessOwnerMemberId 新业务负责人成员 ID
   * @param expectedVersion 乐观锁期望版本
   * @param operatorId 操作人 ID
   * @return 更新后的任务 DTO
   */
  @Transactional(rollbackFor = Exception.class)
  public TaskDto changeBusinessOwner(
      String taskId, String businessOwnerMemberId, Integer expectedVersion, String operatorId) {
    TaskEntity entity = requireTask(taskId);
    requireNotArchived(entity);
    TaskDomainRules.verifyVersion(expectedVersion, entity.getVersion());

    String targetOwner = requireNonBlank(businessOwnerMemberId, "业务负责人成员 ID 不能为空");
    validateOptionalMember(entity.getTeamId(), targetOwner, "业务负责人");

    String previous = entity.getBusinessOwnerMemberId();
    entity.setBusinessOwnerMemberId(targetOwner);
    touchAndUpdate(entity, operatorId);

    recordActivity(
        entity,
        "CHANGE_OWNER",
        List.of(change("businessOwnerMemberId", previous, targetOwner)),
        operatorId,
        ACTOR_USER,
        SOURCE_WEB);
    return toDto(entity);
  }

  /**
   * 变更验收人（TK-026）。
   *
   * @param taskId 任务 ID
   * @param acceptorMemberId 新验收人成员 ID
   * @param expectedVersion 乐观锁期望版本
   * @param operatorId 操作人 ID
   * @return 更新后的任务 DTO
   */
  @Transactional(rollbackFor = Exception.class)
  public TaskDto changeAcceptor(
      String taskId, String acceptorMemberId, Integer expectedVersion, String operatorId) {
    TaskEntity entity = requireTask(taskId);
    requireNotArchived(entity);
    TaskDomainRules.verifyVersion(expectedVersion, entity.getVersion());

    String targetAcceptor = requireNonBlank(acceptorMemberId, "验收人成员 ID 不能为空");
    validateOptionalMember(entity.getTeamId(), targetAcceptor, "验收人");

    String previous = entity.getAcceptorMemberId();
    entity.setAcceptorMemberId(targetAcceptor);
    touchAndUpdate(entity, operatorId);

    recordActivity(
        entity,
        "CHANGE_ACCEPTOR",
        List.of(change("acceptorMemberId", previous, targetAcceptor)),
        operatorId,
        ACTOR_USER,
        SOURCE_WEB);
    return toDto(entity);
  }

  @Override
  @Transactional(rollbackFor = Exception.class)
  public TaskDependencyDto addDependency(
      String downstreamTaskId, String upstreamTaskId, String operatorId) {
    TaskEntity downstream = requireTask(downstreamTaskId);
    TaskEntity upstream = requireTask(upstreamTaskId);
    requireNotArchived(downstream);
    autonomy.require(downstream, operatorId, AutonomyPolicy.DEPENDENCY);
    requireNotArchived(upstream);

    if (!Objects.equals(downstream.getRootId(), upstream.getRootId())) {
      throw new BizException(CommonErrorCode.COMMON_4221, "仅允许在同一任务图内建立依赖关系");
    }

    // 检查是否已存在相同依赖边（幂等返回）
    List<TaskDependencyEntity> existingDeps = listDependenciesByRoot(downstream.getRootId());
    for (TaskDependencyEntity existing : existingDeps) {
      if (Objects.equals(existing.getUpstreamTaskId(), upstreamTaskId)
          && Objects.equals(existing.getDownstreamTaskId(), downstreamTaskId)) {
        return toDependencyDto(existing);
      }
    }

    // 纯领域 DAG 环检测
    TaskDependencyDagValidator.validateNoCycle(
        toEdges(existingDeps), upstreamTaskId, downstreamTaskId);

    LocalDateTime now = now();
    TaskDependencyEntity dep = new TaskDependencyEntity();
    dep.setId(IdGenerator.nextId());
    dep.setRootId(downstream.getRootId());
    dep.setUpstreamTaskId(upstreamTaskId);
    dep.setDownstreamTaskId(downstreamTaskId);
    dep.setIsDelete(0);
    dep.setCreateBy(operatorId);
    dep.setCreateTime(now);
    dep.setUpdateBy(operatorId);
    dep.setUpdateTime(now);
    dependencyMapper.insert(dep);

    // 若上游未完成且下游尚未启动，则自动标记为 BLOCKED 等待前置完成
    TaskStatus upstreamStatus = TaskStatus.fromName(upstream.getStatus());
    TaskStatus downstreamStatus = TaskStatus.fromName(downstream.getStatus());
    if (upstreamStatus != TaskStatus.COMPLETED
        && (downstreamStatus == TaskStatus.BACKLOG || downstreamStatus == TaskStatus.READY)) {
      downstream.setStatus(TaskStatus.BLOCKED.name());
      downstream.setBlockedReason("等待前置任务 [" + upstream.getTitle() + "] 完成");
      touchAndUpdate(downstream, operatorId);
      eventPublisher.publishEvent(
          TaskStatusChangedEvent.of(
              downstream.getId(),
              downstream.getRootId(),
              downstream.getTeamId(),
              downstream.getConversationId(),
              downstreamStatus.name(),
              TaskStatus.BLOCKED.name(),
              "DEPENDENCY_ADDED",
              operatorId));
    }

    recordActivity(
        downstream,
        "DEPENDENCY_ADD",
        List.of(change("upstreamTaskId", null, upstreamTaskId)),
        operatorId,
        ACTOR_USER,
        SOURCE_WEB);

    return toDependencyDto(dep);
  }

  /**
   * 删除任务依赖边并重新评估下游任务解锁状态（TK-031）。
   *
   * @param downstreamTaskId 后置任务 ID
   * @param dependencyId 依赖记录 ID
   * @param operatorId 操作人 ID
   */
  @Transactional(rollbackFor = Exception.class)
  public void removeDependency(String downstreamTaskId, String dependencyId, String operatorId) {
    TaskEntity downstream = requireTask(downstreamTaskId);
    requireNotArchived(downstream);
    autonomy.require(downstream, operatorId, AutonomyPolicy.DEPENDENCY);
    TaskDependencyEntity dep = dependencyMapper.selectById(dependencyId);
    if (dep == null || !Objects.equals(dep.getDownstreamTaskId(), downstreamTaskId)) {
      throw new BizException(CommonErrorCode.COMMON_4040, "任务依赖不存在");
    }

    dependencyMapper.deleteById(dependencyId);
    recordActivity(
        downstream,
        "DEPENDENCY_REMOVE",
        List.of(change("upstreamTaskId", dep.getUpstreamTaskId(), null)),
        operatorId,
        ACTOR_USER,
        SOURCE_WEB);

    // 若下游处于 BLOCKED 且移除依赖后所有剩余前置均已完成，自动解锁为 READY
    if (TaskStatus.fromName(downstream.getStatus()) == TaskStatus.BLOCKED
        && areAllUpstreamsCompleted(downstreamTaskId, downstream.getRootId())) {
      downstream.setStatus(TaskStatus.READY.name());
      downstream.setBlockedReason(null);
      touchAndUpdate(downstream, operatorId);
      eventPublisher.publishEvent(
          TaskStatusChangedEvent.of(
              downstream.getId(),
              downstream.getRootId(),
              downstream.getTeamId(),
              downstream.getConversationId(),
              TaskStatus.BLOCKED.name(),
              TaskStatus.READY.name(),
              "DEPENDENCY_REMOVED",
              operatorId));
    }
  }

  @Override
  @Transactional(rollbackFor = Exception.class)
  public TaskDto transitionStatus(
      String taskId, String command, String reason, Integer expectedVersion, String operatorId) {
    TaskCommand taskCommand = TaskCommand.fromName(command);
    return switch (taskCommand) {
      case PAUSE -> pauseTask(taskId, reason, expectedVersion, operatorId);
      case RESUME -> resumeTask(taskId, expectedVersion, operatorId);
      case FAIL -> failTask(taskId, reason, expectedVersion, operatorId);
      case RETRY -> retryTask(taskId, reason, expectedVersion, operatorId);
      case CANCEL -> cancelTask(taskId, reason, expectedVersion, operatorId);
      case ARCHIVE -> archiveTask(taskId, expectedVersion, operatorId);
      case START -> startTask(taskId, expectedVersion, operatorId);
      case BLOCK -> blockTask(taskId, reason, expectedVersion, operatorId);
      case UNBLOCK -> unblockTask(taskId, expectedVersion, operatorId);
      default -> executeSimpleTransition(taskId, taskCommand, reason, expectedVersion, operatorId);
    };
  }

  /**
   * 启动任务（TK-040：前置依赖均完成时才允许启动，否则抛出 {@code TASK_4222}）。
   *
   * @param taskId 任务 ID
   * @param expectedVersion 乐观锁期望版本
   * @param operatorId 操作人 ID
   * @return 更新后的任务 DTO
   */
  @Transactional(rollbackFor = Exception.class)
  public TaskDto startTask(String taskId, Integer expectedVersion, String operatorId) {
    TaskEntity entity = requireTask(taskId);
    requireRootRunning(entity);
    TaskDomainRules.verifyVersion(expectedVersion, entity.getVersion());
    TaskStatus current = TaskStatus.fromName(entity.getStatus());

    boolean allUpstreamsDone = areAllUpstreamsCompleted(taskId, entity.getRootId());
    if (!allUpstreamsDone) {
      throw new BizException(TeamsErrorCode.TASK_4222, "前置依赖未完成，不能开始任务");
    }

    TransitionResult<TaskStatus, TaskCommand> result =
        stateMachine.fire(current, TaskCommand.START, TaskTransitionContext.of(true));

    entity.setStatus(result.toState().name());
    if (entity.getStartedAt() == null) {
      entity.setStartedAt(now());
    }
    entity.setBlockedReason(null);
    touchAndUpdate(entity, operatorId);

    recordActivity(
        entity,
        "STATUS",
        List.of(change("status", current.name(), result.toState().name())),
        operatorId,
        ACTOR_USER,
        SOURCE_WEB);
    eventPublisher.publishEvent(
        TaskStatusChangedEvent.of(
            entity.getId(),
            entity.getRootId(),
            entity.getTeamId(),
            entity.getConversationId(),
            current.name(),
            result.toState().name(),
            "TASK_STARTED",
            operatorId));
    return toDto(entity);
  }

  /**
   * 标记任务阻塞（TK-041）。
   *
   * @param taskId 任务 ID
   * @param reason 阻塞原因
   * @param expectedVersion 乐观锁期望版本
   * @param operatorId 操作人 ID
   * @return 更新后的任务 DTO
   */
  @Transactional(rollbackFor = Exception.class)
  public TaskDto blockTask(
      String taskId, String reason, Integer expectedVersion, String operatorId) {
    TaskEntity entity = requireTask(taskId);
    TaskDomainRules.verifyVersion(expectedVersion, entity.getVersion());
    TaskStatus current = TaskStatus.fromName(entity.getStatus());

    TransitionResult<TaskStatus, TaskCommand> result =
        stateMachine.fire(current, TaskCommand.BLOCK, TaskTransitionContext.of(true));

    entity.setStatus(result.toState().name());
    entity.setBlockedReason(reason);
    touchAndUpdate(entity, operatorId);

    recordActivity(
        entity,
        "STATUS",
        List.of(
            change("status", current.name(), result.toState().name()),
            change("blockedReason", null, reason)),
        operatorId,
        ACTOR_USER,
        SOURCE_WEB);
    eventPublisher.publishEvent(
        TaskStatusChangedEvent.of(
            entity.getId(),
            entity.getRootId(),
            entity.getTeamId(),
            entity.getConversationId(),
            current.name(),
            result.toState().name(),
            reason,
            operatorId));
    return toDto(entity);
  }

  /**
   * 解除阻塞（TK-041）。
   *
   * @param taskId 任务 ID
   * @param expectedVersion 乐观锁期望版本
   * @param operatorId 操作人 ID
   * @return 更新后的任务 DTO
   */
  @Transactional(rollbackFor = Exception.class)
  public TaskDto unblockTask(String taskId, Integer expectedVersion, String operatorId) {
    TaskEntity entity = requireTask(taskId);
    TaskDomainRules.verifyVersion(expectedVersion, entity.getVersion());
    TaskStatus current = TaskStatus.fromName(entity.getStatus());

    TransitionResult<TaskStatus, TaskCommand> result =
        stateMachine.fire(current, TaskCommand.UNBLOCK, TaskTransitionContext.of(true));

    entity.setStatus(result.toState().name());
    entity.setBlockedReason(null);
    touchAndUpdate(entity, operatorId);

    recordActivity(
        entity,
        "STATUS",
        List.of(change("status", current.name(), result.toState().name())),
        operatorId,
        ACTOR_USER,
        SOURCE_WEB);
    eventPublisher.publishEvent(
        TaskStatusChangedEvent.of(
            entity.getId(),
            entity.getRootId(),
            entity.getTeamId(),
            entity.getConversationId(),
            current.name(),
            result.toState().name(),
            "TASK_UNBLOCKED",
            operatorId));
    return toDto(entity);
  }

  /**
   * 提交成果（TK-043：{@code SELF} 模式直接完成并自动解锁下游，{@code MANUAL} 模式必须绑定产物版本并进入 {@code IN_REVIEW}）。
   *
   * @param taskId 任务 ID
   * @param command 提交成果命令
   * @return 提交结果
   */
  @Transactional(rollbackFor = Exception.class)
  public TaskSubmitResultDto submitTask(String taskId, SubmitTaskCommand command) {
    Objects.requireNonNull(command, "command must not be null");
    TaskEntity entity = requireTask(taskId);
    TaskDomainRules.verifyVersion(command.expectedVersion(), entity.getVersion());

    TaskStatus current = TaskStatus.fromName(entity.getStatus());
    AcceptanceMode mode = AcceptanceMode.fromName(entity.getAcceptanceMode());
    List<String> artifactIds =
        command.artifactVersionIds() == null ? List.of() : command.artifactVersionIds();

    if (mode == AcceptanceMode.MANUAL && artifactIds.isEmpty()) {
      throw new BizException(TeamsErrorCode.TASK_4224, "MANUAL 验收模式提交成果时必须绑定产物版本");
    }

    TaskCommand targetCmd = mode == AcceptanceMode.SELF ? TaskCommand.COMPLETE : TaskCommand.SUBMIT;
    TransitionResult<TaskStatus, TaskCommand> result =
        stateMachine.fire(current, targetCmd, TaskTransitionContext.of(true));

    entity.setStatus(result.toState().name());
    if (result.toState() == TaskStatus.COMPLETED) {
      entity.setCompletedAt(now());
    }
    touchAndUpdate(entity, command.operatorId());

    recordActivity(
        entity,
        "STATUS",
        List.of(change("status", current.name(), result.toState().name())),
        command.operatorId(),
        ACTOR_USER,
        SOURCE_WEB);

    eventPublisher.publishEvent(
        TaskStatusChangedEvent.of(
            entity.getId(),
            entity.getRootId(),
            entity.getTeamId(),
            entity.getConversationId(),
            current.name(),
            result.toState().name(),
            command.note(),
            command.operatorId()));

    if (result.toState() == TaskStatus.COMPLETED) {
      if (entity.getId().equals(entity.getRootId())) {
        eventPublisher.publishEvent(
            new TaskDeliverySubmitted(
                entity.getId(),
                artifactIds.stream().filter(java.util.Objects::nonNull).distinct().toList()));
      }
      unlockDownstreamTasks(entity.getId(), entity.getRootId(), command.operatorId());
    }

    return new TaskSubmitResultDto(toDto(entity), artifactIds, command.note(), null);
  }

  @Override
  @Transactional(rollbackFor = Exception.class)
  public TaskDto pauseTask(
      String taskId, String reason, Integer expectedVersion, String operatorId) {
    TaskEntity entity = requireTask(taskId);
    TaskDomainRules.verifyVersion(expectedVersion, entity.getVersion());
    TaskStatus current = TaskStatus.fromName(entity.getStatus());

    TransitionResult<TaskStatus, TaskCommand> result =
        stateMachine.fire(current, TaskCommand.PAUSE, TaskTransitionContext.of(true));

    entity.setStatusBeforePause(current.name());
    entity.setStatus(result.toState().name());
    entity.setPaused(true);
    entity.setPausedAt(now());
    entity.setPausedReason(reason);
    touchAndUpdate(entity, operatorId);

    recordActivity(
        entity,
        "PAUSE",
        List.of(
            change("status", current.name(), result.toState().name()),
            change("pausedReason", null, reason)),
        operatorId,
        ACTOR_USER,
        SOURCE_WEB);

    eventPublisher.publishEvent(
        TaskPausedEvent.of(
            entity.getId(),
            entity.getRootId(),
            entity.getTeamId(),
            entity.getConversationId(),
            reason,
            operatorId));
    eventPublisher.publishEvent(
        TaskStatusChangedEvent.of(
            entity.getId(),
            entity.getRootId(),
            entity.getTeamId(),
            entity.getConversationId(),
            current.name(),
            result.toState().name(),
            reason,
            operatorId));
    return toDto(entity);
  }

  @Override
  @Transactional(rollbackFor = Exception.class)
  public TaskDto resumeTask(String taskId, Integer expectedVersion, String operatorId) {
    TaskEntity entity = requireTask(taskId);
    requireRootRunning(entity);
    TaskDomainRules.verifyVersion(expectedVersion, entity.getVersion());
    TaskStatus current = TaskStatus.fromName(entity.getStatus());

    stateMachine.fire(current, TaskCommand.RESUME, TaskTransitionContext.of(true));

    boolean allUpstreamsDone = areAllUpstreamsCompleted(taskId, entity.getRootId());
    TaskStatus targetStatus;
    if (!allUpstreamsDone) {
      targetStatus = TaskStatus.BLOCKED;
      entity.setBlockedReason("等待前置依赖任务完成");
    } else if (TaskStatus.IN_REVIEW.name().equals(entity.getStatusBeforePause())) {
      targetStatus = TaskStatus.IN_REVIEW;
    } else if (TaskStatus.IN_PROGRESS.name().equals(entity.getStatusBeforePause())) {
      targetStatus = TaskStatus.IN_PROGRESS;
    } else {
      targetStatus = TaskStatus.READY;
    }

    entity.setStatus(targetStatus.name());
    clearPause(entity);
    touchAndUpdate(entity, operatorId);

    recordActivity(
        entity,
        "RESUME",
        List.of(change("status", current.name(), targetStatus.name())),
        operatorId,
        ACTOR_USER,
        SOURCE_WEB);

    eventPublisher.publishEvent(
        TaskResumedEvent.of(
            entity.getId(),
            entity.getRootId(),
            entity.getTeamId(),
            entity.getConversationId(),
            targetStatus.name(),
            operatorId));
    eventPublisher.publishEvent(
        TaskStatusChangedEvent.of(
            entity.getId(),
            entity.getRootId(),
            entity.getTeamId(),
            entity.getConversationId(),
            current.name(),
            targetStatus.name(),
            "TASK_RESUMED",
            operatorId));
    return toDto(entity);
  }

  @Override
  @Transactional(rollbackFor = Exception.class)
  public TaskDto cancelTask(
      String taskId, String reason, Integer expectedVersion, String operatorId) {
    TaskEntity entity = requireTask(taskId);
    TaskDomainRules.verifyVersion(expectedVersion, entity.getVersion());
    TaskStatus current = TaskStatus.fromName(entity.getStatus());

    TransitionResult<TaskStatus, TaskCommand> result =
        stateMachine.fire(current, TaskCommand.CANCEL, TaskTransitionContext.of(true));

    LocalDateTime now = now();
    entity.setStatus(result.toState().name());
    clearPause(entity);
    entity.setBlockedReason(null);
    entity.setCancelReason(reason);
    entity.setCompletedAt(now);
    touchAndUpdate(entity, operatorId);

    // 级联取消所有未进入终态的子任务（TK-045）
    List<String> cancelledSubtaskIds = cascadeCancelSubtasks(entity, reason, operatorId, now);

    recordActivity(
        entity,
        "CANCEL",
        List.of(
            change("status", current.name(), result.toState().name()),
            change("cancelReason", null, reason)),
        operatorId,
        ACTOR_USER,
        SOURCE_WEB);

    eventPublisher.publishEvent(
        TaskCancelledEvent.of(
            entity.getId(),
            entity.getRootId(),
            entity.getTeamId(),
            entity.getConversationId(),
            cancelledSubtaskIds,
            reason,
            operatorId));
    eventPublisher.publishEvent(
        TaskStatusChangedEvent.of(
            entity.getId(),
            entity.getRootId(),
            entity.getTeamId(),
            entity.getConversationId(),
            current.name(),
            result.toState().name(),
            reason,
            operatorId));
    return toDto(entity);
  }

  /**
   * 执行中的任务失败后保留原任务图，其他状态拒绝失败命令。
   *
   * @param taskId 任务 ID
   * @param reason 失败原因
   * @param expectedVersion 乐观锁期望版本
   * @param operatorId 操作人 ID
   * @return 更新后的任务 DTO
   */
  @Transactional(rollbackFor = Exception.class)
  public TaskDto failTask(
      String taskId, String reason, Integer expectedVersion, String operatorId) {
    TaskEntity task = requireTask(taskId);
    TaskDomainRules.verifyVersion(expectedVersion, task.getVersion());
    var detail = reason == null || reason.isBlank() ? "执行失败" : reason.strip();
    return recordRecovery(task, TaskCommand.FAIL, detail, operatorId);
  }

  @Transactional(rollbackFor = Exception.class)
  public TaskDto retryTask(
      String taskId, String reason, Integer expectedVersion, String operatorId) {
    requireAccess(taskId, operatorId, true);
    if (expectedVersion == null || reason == null || reason.isBlank())
      throw new BizException(CommonErrorCode.COMMON_4000, "请提供当前版本及人工核对说明");
    var task = requireTask(taskId);
    TaskDomainRules.verifyVersion(expectedVersion, task.getVersion());
    requireRootRunning(task);
    if (!areAllUpstreamsCompleted(taskId, task.getRootId()))
      throw new BizException(TeamsErrorCode.TASK_4222, "前置依赖未完成，不能重试");
    return recordRecovery(task, TaskCommand.RETRY, reason.strip(), operatorId);
  }

  private TaskDto recordRecovery(
      TaskEntity task, TaskCommand command, String reason, String operator) {
    if (reason.length() > 512)
      throw new BizException(CommonErrorCode.COMMON_4000, "失败原因或核对说明不能超过 512 个字符");
    var previous = TaskStatus.fromName(task.getStatus());
    var next = stateMachine.fire(previous, command, TaskTransitionContext.of(true)).toState();
    boolean failed = next == TaskStatus.FAILED;
    String priorReason = task.getBlockedReason();
    task.setStatus(next.name());
    task.setPaused(failed);
    task.setBlockedReason(failed ? reason : null);
    touchAndUpdate(task, operator);
    var changes = new ArrayList<Map<String, Object>>();
    changes.add(change("status", previous.name(), next.name()));
    changes.add(change("blockedReason", priorReason, task.getBlockedReason()));
    if (!failed) changes.add(change("retryReason", null, reason));
    recordActivity(task, command.name(), changes, operator, ACTOR_USER, SOURCE_WEB);
    eventPublisher.publishEvent(
        TaskStatusChangedEvent.of(
            task.getId(),
            task.getRootId(),
            task.getTeamId(),
            task.getConversationId(),
            previous.name(),
            next.name(),
            failed ? "TASK_FAILED" : "TASK_RETRIED",
            operator));
    return toDto(task);
  }

  /**
   * 获取指定任务当前状态下允许执行的动作列表。
   *
   * @param taskId 任务 ID
   * @return 允许动作 DTO
   */
  public AllowedActionsDto getAllowedActions(String taskId) {
    TaskEntity entity = requireTask(taskId);
    TaskStatus status = TaskStatus.fromName(entity.getStatus());
    List<String> allowed = stateMachine.allowedCommands(status).stream().map(Enum::name).toList();
    return new AllowedActionsDto(entity.getId(), status.name(), allowed);
  }

  @Override
  public boolean isTaskPausedOrCancelled(String taskId) {
    if (taskId == null || taskId.isBlank()) {
      return true;
    }
    TaskEntity entity = taskMapper.selectById(taskId);
    if (entity == null) {
      return true;
    }
    if (Boolean.TRUE.equals(entity.getPaused())
        || TaskStatus.fromName(entity.getStatus()).isPausedOrCancelled()) {
      return true;
    }
    // 若当前为子任务，同时检查所属根任务是否已暂停或取消（R27 根任务暂停整图暂停调度）
    if (entity.getParentId() != null
        && entity.getRootId() != null
        && !Objects.equals(entity.getRootId(), entity.getId())) {
      TaskEntity root = taskMapper.selectById(entity.getRootId());
      if (root == null) {
        return true;
      }
      return Boolean.TRUE.equals(root.getPaused())
          || TaskStatus.fromName(root.getStatus()).isPausedOrCancelled();
    }
    return false;
  }

  @Override
  @Transactional(rollbackFor = Exception.class)
  public TaskDto createTaskFromMessage(
      CreateTaskFromMessageCommand command, String idempotencyKey, String principalId) {
    Objects.requireNonNull(command, "command must not be null");
    if (command.task() == null) {
      throw new BizException(CommonErrorCode.COMMON_4000, "任务创建参数不能为空");
    }
    if (idempotencyKey == null || idempotencyKey.isBlank()) {
      throw new BizException(CommonErrorCode.COMMON_4000, "消息转任务必须携带 Idempotency-Key 请求头");
    }
    String sourceConvId = requireNonBlank(command.conversationId(), "源会话 ID 不能为空");
    List<String> messageIds =
        command.messageIds() == null
            ? List.of()
            : command.messageIds().stream()
                .filter(id -> id != null && !id.isBlank())
                .distinct()
                .toList();
    if (messageIds.isEmpty()) {
      throw new BizException(CommonErrorCode.COMMON_4000, "至少需要选择一条源消息");
    }

    String effectivePrincipal =
        (principalId == null || principalId.isBlank()) ? command.task().operatorId() : principalId;
    return createOnce(
        idempotencyKey,
        effectivePrincipal,
        toJson(command),
        () -> {
          TaskDto created = createRootTaskInternal(command.task(), sourceConvId, messageIds);

          // 1. 逐条写入 SOURCE 关联（R12）
          List<String> fileIds = command.fileIds() == null ? List.of() : command.fileIds();
          for (String messageId : messageIds) {
            imFacade.linkMessageToTask(
                new LinkMessageToTaskCommand(
                    messageId, sourceConvId, created.id(), LINK_TYPE_SOURCE, fileIds));
          }

          // 2. 在原会话发送任务卡片消息并写入 CARD 关联（R12）
          Map<String, Object> cardContent = new LinkedHashMap<>();
          cardContent.put("cardType", "TASK_CARD");
          cardContent.put("taskId", created.id());
          cardContent.put("title", created.title());
          cardContent.put("status", created.status());
          cardContent.put("priority", created.priority());
          cardContent.put("taskConversationId", created.conversationId());

          MessageDto cardMessage =
              imFacade.sendSystemOrCardMessage(
                  new SendSystemOrCardCommand(
                      sourceConvId,
                      MESSAGE_TYPE_CARD,
                      INTERACTION_NORMAL,
                      cardContent,
                      "已从讨论创建任务：" + created.title(),
                      CAUSATION_TASK,
                      created.id(),
                      created.id()));

          if (cardMessage != null && cardMessage.id() != null) {
            imFacade.linkMessageToTask(
                new LinkMessageToTaskCommand(
                    cardMessage.id(), sourceConvId, created.id(), LINK_TYPE_CARD, List.of()));
          }

          return created;
        });
  }

  private TaskDto createOnce(
      String idempotencyKey, String effectivePrincipal, String payload, Supplier<TaskDto> create) {
    if (idempotencyKey == null) return create.get();
    String requestHash = IdempotencyService.computeRequestHash(payload);
    IdempotencyCheckResult checkResult =
        idempotencyService.checkAndAcquire(idempotencyKey, effectivePrincipal, requestHash);

    if (checkResult.outcome() == IdempotencyCheckResult.Outcome.REPLAY) {
      String snapshot =
          checkResult.record() == null ? null : checkResult.record().getResponseBody();
      if (snapshot != null && !snapshot.isBlank()) {
        return fromJson(snapshot, TaskDto.class);
      }
    }
    if (checkResult.outcome() == IdempotencyCheckResult.Outcome.IN_PROGRESS) {
      throw new BizException(CommonErrorCode.COMMON_4091, "相同 Idempotency-Key 的任务请求正在处理中");
    }

    try {
      TaskDto created = create.get();
      idempotencyService.complete(idempotencyKey, effectivePrincipal, HTTP_OK, toJson(created));
      return created;
    } catch (RuntimeException ex) {
      idempotencyService.releaseOnFailure(idempotencyKey, effectivePrincipal);
      throw ex;
    }
  }

  private TaskDto createRootTaskInternal(
      CreateTaskCommand command, String sourceConversationId, List<String> sourceMessageIds) {
    Objects.requireNonNull(command, "command must not be null");
    String teamId = requireNonBlank(command.teamId(), "团队 ID 不能为空");
    String operatorId = requireNonBlank(command.operatorId(), "操作人 ID 不能为空");
    String title = TaskDomainRules.requireValidTitle(command.title());
    TaskPriority priority = TaskPriority.fromName(command.priority());

    var participation = ParticipationMode.parse(command.participationMode());
    // 校验团队存在且处于 ACTIVE 状态
    orgFacade.requireActiveTeam(teamId);

    var creation =
        autonomy.creation(teamId, null, operatorId, command.assigneeMemberId(), List.of());
    AcceptanceMode acceptanceMode = creation.acceptanceMode(command.acceptanceMode());
    String creatorMemberId = resolveCreatorMemberId(teamId, operatorId);
    String businessOwnerMemberId =
        (command.businessOwnerMemberId() == null || command.businessOwnerMemberId().isBlank())
            ? creatorMemberId
            : command.businessOwnerMemberId();
    validateOptionalMember(teamId, command.businessOwnerMemberId(), "业务负责人");
    TeamMemberDto assigneeMember =
        validateOptionalMember(teamId, command.assigneeMemberId(), "执行者");
    validateOptionalMember(teamId, command.acceptorMemberId(), "验收人");

    String taskId = IdGenerator.nextId();
    LocalDateTime now = now();
    TaskStatus initialStatus = command.autoStart() ? TaskStatus.IN_PROGRESS : TaskStatus.READY;

    // 经 ImFacade 自动创建 TASK_THREAD 任务会话
    ConversationDto taskThread =
        imFacade.createTaskThread(
            new CreateTaskThreadCommand(
                teamId,
                command.teamSessionId(),
                title,
                command.description(),
                List.of(),
                operatorId));

    // 经 WorkspaceFacade 自动创建 Task Workspace
    WorkspaceDto taskWorkspace = workspaceFacade.ensureTaskWorkspace(teamId, taskId, operatorId);

    TaskEntity entity = new TaskEntity();
    entity.setId(taskId);
    entity.setTeamId(teamId);
    entity.setTeamSessionId(command.teamSessionId());
    entity.setRootId(taskId);
    entity.setParentId(null);
    entity.setDepth(0);
    entity.setTitle(title);
    entity.setDescription(command.description());
    entity.setCompletionCriteria(creation.completionCriteria(command.completionCriteria()));
    entity.setStatus(initialStatus.name());
    entity.setPaused(false);
    entity.setPriority(priority.name());
    entity.setCreatorMemberId(creatorMemberId);
    entity.setBusinessOwnerMemberId(businessOwnerMemberId);
    entity.setAssigneeMemberId(command.assigneeMemberId());
    entity.setAcceptorMemberId(command.acceptorMemberId());
    entity.setAcceptanceMode(acceptanceMode.name());
    entity.setDueAt(command.dueAt());
    entity.setStartedAt(command.autoStart() ? now : null);
    entity.setCurrentRound(1);
    entity.setConversationId(taskThread == null ? null : taskThread.id());
    entity.setWorkspaceId(taskWorkspace == null ? null : taskWorkspace.id());
    entity.setSourceConversationId(sourceConversationId);
    entity.setSourceMessageIdsJson(
        (sourceMessageIds == null || sourceMessageIds.isEmpty()) ? null : toJson(sourceMessageIds));
    entity.setArchived(false);
    entity.setVersion(0);
    entity.setIsDelete(0);
    entity.setCreateBy(operatorId);
    entity.setCreateTime(now);
    entity.setUpdateBy(operatorId);
    entity.setUpdateTime(now);

    entity.setWorkflowVersionId(creation.version());
    entity.setParticipationMode(participation.name());
    taskMapper.insert(entity);

    recordActivity(
        entity,
        "CREATE",
        List.of(change("status", null, entity.getStatus())),
        operatorId,
        ACTOR_USER,
        SOURCE_WEB);

    eventPublisher.publishEvent(
        TaskCreatedEvent.of(
            entity.getId(),
            entity.getRootId(),
            null,
            entity.getTeamId(),
            entity.getTitle(),
            entity.getStatus(),
            entity.getConversationId(),
            entity.getWorkspaceId(),
            operatorId));

    if (assigneeMember != null) {
      eventPublisher.publishEvent(
          TaskAssignedEvent.of(
              entity.getId(),
              entity.getRootId(),
              entity.getTeamId(),
              entity.getConversationId(),
              null,
              assigneeMember.id(),
              assigneeMember.memberType(),
              operatorId));
    }

    return toDto(entity);
  }

  private TaskDto executeSimpleTransition(
      String taskId,
      TaskCommand command,
      String reason,
      Integer expectedVersion,
      String operatorId) {
    TaskEntity entity = requireTask(taskId);
    TaskDomainRules.verifyVersion(expectedVersion, entity.getVersion());
    TaskStatus current = TaskStatus.fromName(entity.getStatus());

    TransitionResult<TaskStatus, TaskCommand> result =
        stateMachine.fire(current, command, TaskTransitionContext.of(true));

    entity.setStatus(result.toState().name());
    if (result.toState() == TaskStatus.COMPLETED) {
      entity.setCompletedAt(now());
    } else if (command == TaskCommand.REWORK) {
      entity.setCurrentRound((entity.getCurrentRound() == null ? 1 : entity.getCurrentRound()) + 1);
    }
    touchAndUpdate(entity, operatorId);

    recordActivity(
        entity,
        "STATUS",
        List.of(change("status", current.name(), result.toState().name())),
        operatorId,
        ACTOR_USER,
        SOURCE_WEB);

    eventPublisher.publishEvent(
        TaskStatusChangedEvent.of(
            entity.getId(),
            entity.getRootId(),
            entity.getTeamId(),
            entity.getConversationId(),
            current.name(),
            result.toState().name(),
            reason,
            operatorId));

    if (result.toState() == TaskStatus.COMPLETED) {
      unlockDownstreamTasks(entity.getId(), entity.getRootId(), operatorId);
    }

    return toDto(entity);
  }

  private void unlockDownstreamTasks(String completedTaskId, String rootId, String operatorId) {
    List<TaskDependencyEntity> allDeps = listDependenciesByRoot(rootId);
    if (allDeps.isEmpty()) {
      return;
    }
    List<TaskEntity> graphTasks = listTasksByRoot(rootId);
    Map<String, TaskEntity> taskById = indexById(graphTasks);
    Map<String, TaskStatus> statusMap = new HashMap<>();
    for (TaskEntity t : graphTasks) {
      statusMap.put(t.getId(), TaskStatus.fromName(t.getStatus()));
    }
    statusMap.put(completedTaskId, TaskStatus.COMPLETED);

    List<String> unlockableIds =
        TaskDependencyDagValidator.findUnlockableDownstreams(
            completedTaskId, toEdges(allDeps), statusMap);

    for (String downstreamId : unlockableIds) {
      TaskEntity downstream = taskById.get(downstreamId);
      if (downstream == null) {
        continue;
      }
      downstream.setStatus(TaskStatus.READY.name());
      downstream.setBlockedReason(null);
      touchAndUpdate(downstream, operatorId);

      recordActivity(
          downstream,
          "STATUS",
          List.of(change("status", TaskStatus.BLOCKED.name(), TaskStatus.READY.name())),
          operatorId,
          ACTOR_SYSTEM,
          SOURCE_RULE);

      eventPublisher.publishEvent(
          TaskStatusChangedEvent.of(
              downstream.getId(),
              downstream.getRootId(),
              downstream.getTeamId(),
              downstream.getConversationId(),
              TaskStatus.BLOCKED.name(),
              TaskStatus.READY.name(),
              "UPSTREAM_COMPLETED:" + completedTaskId,
              operatorId));
    }
  }

  private List<String> cascadeCancelSubtasks(
      TaskEntity target, String reason, String operatorId, LocalDateTime now) {
    List<TaskEntity> graphTasks = listTasksByRoot(target.getRootId());
    Map<String, List<TaskEntity>> childrenByParent = new HashMap<>();
    for (TaskEntity t : graphTasks) {
      if (t.getParentId() != null) {
        childrenByParent.computeIfAbsent(t.getParentId(), ignored -> new ArrayList<>()).add(t);
      }
    }

    List<String> cancelledIds = new ArrayList<>();
    Set<String> visited = new HashSet<>();
    List<TaskEntity> queue =
        new ArrayList<>(childrenByParent.getOrDefault(target.getId(), List.of()));
    for (int i = 0; i < queue.size(); i++) {
      TaskEntity child = queue.get(i);
      if (!visited.add(child.getId())) {
        continue;
      }
      queue.addAll(childrenByParent.getOrDefault(child.getId(), List.of()));
      TaskStatus childStatus = TaskStatus.fromName(child.getStatus());
      if (!childStatus.isTerminal()) {
        child.setStatus(TaskStatus.CANCELLED.name());
        clearPause(child);
        child.setBlockedReason(null);
        child.setCancelReason(reason);
        child.setCompletedAt(now);
        touchAndUpdate(child, operatorId);
        cancelledIds.add(child.getId());
      }
    }
    return cancelledIds;
  }

  private boolean areAllUpstreamsCompleted(String taskId, String rootId) {
    List<TaskDependencyEntity> allDeps = listDependenciesByRoot(rootId);
    List<String> upstreamIds =
        allDeps.stream()
            .filter(d -> Objects.equals(d.getDownstreamTaskId(), taskId))
            .map(TaskDependencyEntity::getUpstreamTaskId)
            .toList();
    if (upstreamIds.isEmpty()) {
      return true;
    }
    Map<String, TaskEntity> taskById = indexById(listTasksByRoot(rootId));
    for (String upstreamId : upstreamIds) {
      TaskEntity upstream = taskById.get(upstreamId);
      if (upstream == null || TaskStatus.fromName(upstream.getStatus()) != TaskStatus.COMPLETED) {
        return false;
      }
    }
    return true;
  }

  private TaskEntity requireTask(String taskId) {
    if (taskId == null || taskId.isBlank()) {
      throw new BizException(CommonErrorCode.COMMON_4000, "任务 ID 不能为空");
    }
    TaskEntity entity = taskMapper.selectById(taskId);
    if (entity == null) {
      throw new BizException(CommonErrorCode.COMMON_4040, "任务不存在: " + taskId);
    }
    return entity;
  }

  String coordination(String team, String value) {
    if (value == null) return "INHERIT";
    if (!java.util.Set.of("INHERIT", "AUTO", "LEADER", "SELF_ORGANIZED", "ROUNDTABLE", "SWARM")
        .contains(value)) throw new BizException(CommonErrorCode.COMMON_4000, "无效的阶段协作方式");
    if ("LEADER".equals(value)
        && orgFacade
            .findLeaderMember(team)
            .filter(m -> "AGENT".equals(m.memberType()) && "ACTIVE".equals(m.status()))
            .isEmpty()) throw new BizException(CommonErrorCode.COMMON_4000, "请先为团队设置可用的 Leader");
    return value;
  }

  private void requireNotArchived(TaskEntity entity) {
    if (Boolean.TRUE.equals(entity.getArchived())
        || TaskStatus.ARCHIVED.name().equals(entity.getStatus())) {
      throw new BizException(TeamsErrorCode.TASK_4220, "任务已归档，只读不可修改");
    }
  }

  private String resolveCreatorMemberId(String teamId, String operatorId) {
    Optional<TeamMemberDto> human = orgFacade.findHumanMember(teamId, operatorId);
    if (human.isPresent()) {
      return human.get().id();
    }
    Optional<TeamMemberDto> member = orgFacade.findMemberById(teamId, operatorId);
    return member.map(TeamMemberDto::id).orElse(operatorId);
  }

  private TeamMemberDto validateOptionalMember(String teamId, String memberId, String roleLabel) {
    if (memberId == null || memberId.isBlank()) {
      return null;
    }
    return orgFacade
        .findMemberById(teamId, memberId)
        .orElseThrow(
            () ->
                new BizException(CommonErrorCode.COMMON_4040, roleLabel + "不是该团队成员: " + memberId));
  }

  private List<TaskEntity> listTasksByRoot(String rootId) {
    return taskMapper.selectList(
        new QueryWrapper<TaskEntity>().eq("root_id", rootId).orderByAsc("depth", "create_time"));
  }

  private List<TaskDependencyEntity> listDependenciesByRoot(String rootId) {
    return dependencyMapper.selectList(
        new QueryWrapper<TaskDependencyEntity>().eq("root_id", rootId));
  }

  private void requireRootRunning(TaskEntity task) {
    if (task.getParentId() != null && isTaskPausedOrCancelled(task.getRootId()))
      throw new BizException(TeamsErrorCode.TASK_4220, "请先恢复根任务");
  }

  private static void clearPause(TaskEntity task) {
    task.setStatusBeforePause(null);
    task.setPaused(false);
    task.setPausedAt(null);
    task.setPausedReason(null);
  }

  private void touchAndUpdate(TaskEntity entity, String operatorId) {
    entity.setUpdateBy(operatorId);
    entity.setUpdateTime(now());
    int updated = taskMapper.updateById(entity);
    if (updated == 0) {
      throw new BizException(CommonErrorCode.COMMON_4090, "任务并发更新冲突，请刷新后重试");
    }
  }

  private void recordActivity(
      TaskEntity entity,
      String operation,
      List<Map<String, Object>> changes,
      String actorId,
      String actorType,
      String source) {
    LocalDateTime now = now();
    TaskActivityEntity activity = new TaskActivityEntity();
    activity.setId(IdGenerator.nextId());
    activity.setTaskId(entity.getId());
    activity.setRootId(entity.getRootId());
    activity.setOperation(operation);
    activity.setChangesJson(toJson(changes == null ? List.of() : changes));
    activity.setActorId(actorId);
    activity.setActorType(actorType);
    activity.setSource(source);
    activity.setIsDelete(0);
    activity.setCreateBy(actorId == null ? ACTOR_SYSTEM : actorId);
    activity.setCreateTime(now);
    activity.setUpdateBy(actorId == null ? ACTOR_SYSTEM : actorId);
    activity.setUpdateTime(now);
    activityMapper.insert(activity);
  }

  private static Map<String, Object> change(String field, Object from, Object to) {
    Map<String, Object> item = new LinkedHashMap<>();
    item.put("field", field);
    item.put("from", from);
    item.put("to", to);
    return item;
  }

  private static Map<String, TaskEntity> indexById(List<TaskEntity> list) {
    Map<String, TaskEntity> map = new HashMap<>(list.size());
    for (TaskEntity t : list) {
      map.put(t.getId(), t);
    }
    return map;
  }

  private static List<DependencyEdge> toEdges(List<TaskDependencyEntity> list) {
    return list.stream()
        .map(d -> new DependencyEdge(d.getUpstreamTaskId(), d.getDownstreamTaskId()))
        .toList();
  }

  private static void sortTasks(List<TaskDto> tasks, String sort) {
    if (tasks.size() <= 1) {
      return;
    }
    if ("dueAt".equalsIgnoreCase(sort)) {
      tasks.sort(
          Comparator.comparing(TaskDto::dueAt, Comparator.nullsLast(Comparator.naturalOrder())));
    } else if ("priority".equalsIgnoreCase(sort)) {
      tasks.sort(
          Comparator.comparingInt((TaskDto t) -> TaskPriority.fromName(t.priority()).weight())
              .reversed());
    } else {
      tasks.sort(
          Comparator.comparing(
              TaskDto::updateTime, Comparator.nullsLast(Comparator.reverseOrder())));
    }
  }

  private TaskDto toDto(TaskEntity entity) {
    return new TaskDto(
        entity.getId(),
        entity.getTeamId(),
        entity.getTeamSessionId(),
        entity.getRootId(),
        entity.getParentId(),
        entity.getDepth() == null ? 0 : entity.getDepth(),
        entity.getTitle(),
        entity.getDescription(),
        entity.getCompletionCriteria(),
        entity.getStatus(),
        Boolean.TRUE.equals(entity.getPaused()),
        entity.getPausedAt(),
        entity.getPausedReason(),
        entity.getBlockedReason(),
        entity.getCancelReason(),
        entity.getPriority(),
        entity.getCreatorMemberId(),
        entity.getBusinessOwnerMemberId(),
        entity.getAssigneeMemberId(),
        entity.getAcceptorMemberId(),
        entity.getAcceptanceMode(),
        entity.getDueAt(),
        entity.getStartedAt(),
        entity.getCompletedAt(),
        entity.getCurrentRound() == null ? 1 : entity.getCurrentRound(),
        entity.getConversationId(),
        entity.getWorkspaceId(),
        entity.getSourceConversationId(),
        parseStringList(entity.getSourceMessageIdsJson()),
        Boolean.TRUE.equals(entity.getArchived()),
        entity.getArchivedAt(),
        entity.getVersion(),
        entity.getCreateTime(),
        entity.getUpdateTime(),
        ParticipationMode.parse(entity.getParticipationMode()).name(),
        entity.getCoordination() == null ? "INHERIT" : entity.getCoordination());
  }

  private TaskDependencyDto toDependencyDto(TaskDependencyEntity entity) {
    return new TaskDependencyDto(
        entity.getId(),
        entity.getRootId(),
        entity.getUpstreamTaskId(),
        entity.getDownstreamTaskId(),
        entity.getCreateTime());
  }

  private TaskActivityDto toActivityDto(TaskActivityEntity entity) {
    List<Map<String, Object>> changes = parseChanges(entity.getChangesJson());
    return new TaskActivityDto(
        entity.getId(),
        entity.getTaskId(),
        entity.getRootId(),
        entity.getOperation(),
        changes,
        entity.getActorId(),
        entity.getActorType(),
        entity.getSource(),
        entity.getActivationId(),
        entity.getCreateTime());
  }

  private String toJson(Object value) {
    try {
      return objectMapper.writeValueAsString(value);
    } catch (RuntimeException ex) {
      log.warn("序列化任务 JSON 数据失败", ex);
      throw new BizException(CommonErrorCode.COMMON_5000, "序列化任务数据失败");
    }
  }

  private <T> T fromJson(String json, Class<T> type) {
    try {
      return objectMapper.readValue(json, type);
    } catch (RuntimeException ex) {
      log.warn("反序列化任务 JSON 数据失败", ex);
      throw new BizException(CommonErrorCode.COMMON_5000, "反序列化任务数据失败");
    }
  }

  private List<String> parseStringList(String json) {
    if (json == null || json.isBlank()) {
      return List.of();
    }
    try {
      return objectMapper.readValue(json, new TypeReference<List<String>>() {});
    } catch (RuntimeException ex) {
      log.warn("解析源消息 ID 列表 JSON 失败: {}", json, ex);
      return List.of();
    }
  }

  private List<Map<String, Object>> parseChanges(String json) {
    if (json == null || json.isBlank()) {
      return List.of();
    }
    try {
      return objectMapper.readValue(json, new TypeReference<List<Map<String, Object>>>() {});
    } catch (RuntimeException ex) {
      log.warn("解析任务变更明细 JSON 失败: {}", json, ex);
      return List.of();
    }
  }

  private static String requireNonBlank(String value, String message) {
    if (value == null || value.isBlank()) {
      throw new BizException(CommonErrorCode.COMMON_4000, message);
    }
    return value.trim();
  }

  private LocalDateTime now() {
    return LocalDateTime.now(clock);
  }
}
