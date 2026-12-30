package com.cimi.teams.agent.application;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import com.cimi.teams.agent.api.AgentFacade;
import com.cimi.teams.agent.api.AgentProfileDto;
import com.cimi.teams.agent.api.AgentProviderDto;
import com.cimi.teams.agent.api.AgentVersionDto;
import com.cimi.teams.agent.api.EvaluatePermissionCommand;
import com.cimi.teams.agent.api.PermissionDecisionDto;
import com.cimi.teams.agent.api.SessionPermissionRuleDto;
import com.cimi.teams.agent.domain.AgentDomainRules;
import com.cimi.teams.agent.domain.AgentProfileStatus;
import com.cimi.teams.agent.domain.AgentProviderType;
import com.cimi.teams.agent.domain.PermissionAction;
import com.cimi.teams.agent.domain.PermissionDecisionSource;
import com.cimi.teams.agent.domain.PermissionDecisionStatus;
import com.cimi.teams.agent.domain.PermissionDecisionValue;
import com.cimi.teams.agent.domain.PermissionEvaluationResult;
import com.cimi.teams.agent.domain.PermissionEvaluatorEngine;
import com.cimi.teams.agent.domain.SessionPermissionRule;
import com.cimi.teams.agent.domain.ToolPolicy;
import com.cimi.teams.agent.domain.ToolPolicyRule;
import com.cimi.teams.agent.infrastructure.AgentDefinitionEntity;
import com.cimi.teams.agent.infrastructure.AgentDefinitionMapper;
import com.cimi.teams.agent.infrastructure.AgentDefinitionVersionEntity;
import com.cimi.teams.agent.infrastructure.AgentDefinitionVersionMapper;
import com.cimi.teams.agent.infrastructure.AgentProviderEntity;
import com.cimi.teams.agent.infrastructure.AgentProviderMapper;
import com.cimi.teams.agent.infrastructure.PermissionDecisionEntity;
import com.cimi.teams.agent.infrastructure.PermissionDecisionMapper;
import com.cimi.teams.agent.infrastructure.SessionPermissionRuleEntity;
import com.cimi.teams.agent.infrastructure.SessionPermissionRuleMapper;
import com.cimi.teams.platform.core.context.RequestContext;
import com.cimi.teams.platform.core.context.RequestContextHolder;
import com.cimi.teams.platform.core.error.BizException;
import com.cimi.teams.platform.core.error.CommonErrorCode;
import com.cimi.teams.platform.core.error.TeamsErrorCode;
import com.cimi.teams.platform.core.id.IdGenerator;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * Agent 定义管理、执行提供方管理与工具权限决策应用服务（AG-060 ~ 062、064 ~ 066、AD-006）。
 *
 * <p>实现对外契约 {@link AgentFacade}，负责事务边界控制、白名单校验、不可变版本管理、工具权限求值落库（{@code
 * agt_permission_decision}）、会话级记住规则落库（{@code agt_session_permission_rule}）以及 Activation
 * 终态未决审批作废（{@code VOIDED}，R21）。
 */
@Service
public class AgentApplicationService
    implements AgentFacade, org.springframework.context.ApplicationEventPublisherAware {
  private org.springframework.context.ApplicationEventPublisher publisher;

  @Override
  public void setApplicationEventPublisher(
      org.springframework.context.ApplicationEventPublisher publisher) {
    this.publisher = publisher;
  }

  private void changed(AgentDefinitionEntity def) {
    publisher.publishEvent(
        new com.cimi.teams.agent.api.AgentProfileChanged(
            def.getId(), def.getStatus(), def.getCurrentVersionNo()));
  }

  private static final ZoneId BEIJING_ZONE = ZoneId.of("Asia/Shanghai");
  private static final String DEFAULT_TOOL_POLICY_JSON = "{\"default\":\"ask\",\"rules\":[]}";
  private static final String DEFAULT_EXTRA_MCP_JSON = "[]";
  private static final String DEFAULT_LIMITS_JSON =
      "{\"maxTurnSeconds\":1800,\"maxTokensPerTurn\":200000,\"maxConcurrentSessions\":10}";
  private static final String JSON_FIELD_DEFAULT = "default";
  private static final String JSON_FIELD_RULES = "rules";
  private static final String JSON_FIELD_TOOL = "tool";
  private static final String JSON_FIELD_PATTERN = "pattern";
  private static final String JSON_FIELD_DECISION = "decision";
  private static final String COL_ACTIVATION_ID = "activation_id";
  private static final String COL_DECISION = "decision";
  private static final String COL_SOURCE = "source";
  private static final String COL_DECIDED_AT = "decided_at";
  private static final String SYSTEM_ACTOR = "system";

  private final AgentProviderMapper providerMapper;
  private final AgentDefinitionMapper definitionMapper;
  private final AgentDefinitionVersionMapper versionMapper;
  private final SessionPermissionRuleMapper sessionRuleMapper;
  private final PermissionDecisionMapper decisionMapper;
  private final ObjectMapper objectMapper;
  private final PermissionEvaluatorEngine evaluatorEngine;

  /**
   * Spring 容器自动注入构造方法。
   *
   * @param providerMapper 执行提供方 Mapper
   * @param definitionMapper Agent 定义 Mapper
   * @param versionMapper Agent 定义版本 Mapper
   * @param sessionRuleMapper 会话级权限规则 Mapper
   * @param decisionMapper 权限决策记录 Mapper
   * @param objectMapper Jackson 3 序列化器
   */
  @Autowired
  public AgentApplicationService(
      AgentProviderMapper providerMapper,
      AgentDefinitionMapper definitionMapper,
      AgentDefinitionVersionMapper versionMapper,
      SessionPermissionRuleMapper sessionRuleMapper,
      PermissionDecisionMapper decisionMapper,
      ObjectMapper objectMapper) {
    this(
        providerMapper,
        definitionMapper,
        versionMapper,
        sessionRuleMapper,
        decisionMapper,
        objectMapper,
        new PermissionEvaluatorEngine());
  }

  /**
   * 显式依赖构造方法（便于单元测试注入自定义求值引擎）。
   *
   * @param providerMapper 执行提供方 Mapper
   * @param definitionMapper Agent 定义 Mapper
   * @param versionMapper Agent 定义版本 Mapper
   * @param sessionRuleMapper 会话级权限规则 Mapper
   * @param decisionMapper 权限决策记录 Mapper
   * @param objectMapper Jackson 3 序列化器
   * @param evaluatorEngine 纯领域权限求值引擎
   */
  AgentApplicationService(
      AgentProviderMapper providerMapper,
      AgentDefinitionMapper definitionMapper,
      AgentDefinitionVersionMapper versionMapper,
      SessionPermissionRuleMapper sessionRuleMapper,
      PermissionDecisionMapper decisionMapper,
      ObjectMapper objectMapper,
      PermissionEvaluatorEngine evaluatorEngine) {
    this.providerMapper = Objects.requireNonNull(providerMapper, "providerMapper must not be null");
    this.definitionMapper =
        Objects.requireNonNull(definitionMapper, "definitionMapper must not be null");
    this.versionMapper = Objects.requireNonNull(versionMapper, "versionMapper must not be null");
    this.sessionRuleMapper =
        Objects.requireNonNull(sessionRuleMapper, "sessionRuleMapper must not be null");
    this.decisionMapper = Objects.requireNonNull(decisionMapper, "decisionMapper must not be null");
    this.objectMapper = Objects.requireNonNull(objectMapper, "objectMapper must not be null");
    this.evaluatorEngine =
        Objects.requireNonNull(evaluatorEngine, "evaluatorEngine must not be null");
  }

  @Override
  public boolean supportsSuspend(String providerCode) {
    return providerMapper.supportsSuspend(providerCode);
  }

  // ==================== AgentFacade 实现 ====================

  @Override
  public Optional<AgentProfileDto> findActiveProfile(String agentDefinitionId) {
    if (agentDefinitionId == null || agentDefinitionId.isBlank()) {
      return Optional.empty();
    }
    AgentDefinitionEntity def = definitionMapper.selectById(agentDefinitionId);
    if (def == null || !AgentProfileStatus.ACTIVE.name().equals(def.getStatus())) {
      return Optional.empty();
    }
    AgentDefinitionVersionEntity version =
        findVersionEntity(def.getId(), def.getCurrentVersionNo());
    return Optional.of(toProfileDto(def, version));
  }

  @Override
  public List<AgentProfileDto> listActiveProfiles() {
    return listProfiles(null, null, false);
  }

  @Override
  @Transactional(rollbackFor = Exception.class)
  public PermissionDecisionDto evaluateToolPermission(EvaluatePermissionCommand command) {
    validateEvaluateCommand(command);

    // 1. 按 (activation_id, tool_call_id) 幂等去重
    PermissionDecisionEntity existing =
        decisionMapper.selectOne(
            new LambdaQueryWrapper<PermissionDecisionEntity>()
                .eq(PermissionDecisionEntity::getActivationId, command.activationId())
                .eq(PermissionDecisionEntity::getToolCallId, command.toolCallId()));
    if (existing != null) {
      if (!Objects.equals(existing.getMemberSessionId(), command.memberSessionId())
          || !Objects.equals(existing.getToolKind(), command.toolKind().trim())
          || !Objects.equals(existing.getArgsDigest(), command.argsDigest()))
        throw new BizException(CommonErrorCode.COMMON_4090, "工具调用标识与已有请求不一致");
      return toDecisionDto(existing);
    }

    // 2. 加载 Agent 定义及对应版本策略
    AgentDefinitionEntity def = definitionMapper.selectById(command.agentDefinitionId());
    if (def == null) {
      throw new BizException(CommonErrorCode.COMMON_4040, "Agent 定义不存在");
    }
    if (!AgentProfileStatus.ACTIVE.name().equals(def.getStatus())) {
      throw new BizException(TeamsErrorCode.TEAM_4225, "Agent 定义已停用，禁止执行工具调用");
    }
    int versionNo =
        command.agentDefinitionVersionNo() != null
            ? command.agentDefinitionVersionNo()
            : def.getCurrentVersionNo();
    AgentDefinitionVersionEntity version = findVersionEntity(def.getId(), versionNo);
    if (version == null) {
      throw new BizException(CommonErrorCode.COMMON_4040, "Agent 定义版本不存在: v" + versionNo);
    }

    ToolPolicy toolPolicy = parseToolPolicy(version.getToolPolicy());

    // 3. 查询当前成员会话下未撤销的会话级记住规则
    List<SessionPermissionRuleEntity> ruleEntities =
        sessionRuleMapper.selectList(
            new LambdaQueryWrapper<SessionPermissionRuleEntity>()
                .eq(SessionPermissionRuleEntity::getMemberSessionId, command.memberSessionId())
                .isNull(SessionPermissionRuleEntity::getRevokedAt)
                .orderByDesc(SessionPermissionRuleEntity::getCreateTime));
    List<SessionPermissionRule> sessionRules = toDomainSessionRules(ruleEntities);

    // 4. 组装待匹配文本（优先参数摘要，其次模式提示或工具标题）
    String matchTarget = resolveMatchTarget(command);
    PermissionEvaluationResult result =
        evaluatorEngine.evaluate(toolPolicy, sessionRules, command.toolKind(), matchTarget);

    // 5. 持久化 agt_permission_decision（含 R21 pattern_hint）
    LocalDateTime now = LocalDateTime.now(BEIJING_ZONE);
    PermissionDecisionEntity entity = new PermissionDecisionEntity();
    entity.setId(IdGenerator.nextId());
    entity.setActivationId(command.activationId());
    entity.setMemberSessionId(command.memberSessionId());
    entity.setToolCallId(command.toolCallId());
    entity.setToolKind(command.toolKind().trim());
    entity.setToolTitle(AgentDomainRules.truncateToolTitle(command.toolTitle()));
    entity.setArgsDigest(AgentDomainRules.truncateArgsDigest(command.argsDigest()));
    entity.setPatternHint(AgentDomainRules.normalizePatternHint(command.rulePatternHint()));
    entity.setSource(result.source().name());
    entity.setRequestedAt(now);

    if (result.status() == PermissionDecisionStatus.DECIDED) {
      entity.setDecision(result.decision().name());
      entity.setDecidedAt(now);
    } else {
      entity.setDecision(null);
      entity.setTodoId(
          (command.todoId() == null || command.todoId().isBlank())
              ? IdGenerator.nextId()
              : command.todoId().trim());
      entity.setDecidedAt(null);
    }

    decisionMapper.insert(entity);
    if (entity.getDecision() != null)
      publisher.publishEvent(
          new com.cimi.teams.agent.api.PermissionDecided(
              entity.getId(),
              entity.getActivationId(),
              entity.getDecision(),
              entity.getSource(),
              entity.getDecidedBy()));
    return toDecisionDto(entity);
  }

  @Override
  @Transactional(rollbackFor = Exception.class)
  public PermissionDecisionDto recordHumanDecision(
      String decisionId,
      String decision,
      boolean rememberInSession,
      String patternHint,
      String actorId) {
    if (decisionId == null || decisionId.isBlank()) {
      throw new BizException(CommonErrorCode.COMMON_4000, "权限决策 ID 不能为空");
    }
    PermissionDecisionEntity entity = decisionMapper.selectById(decisionId);
    if (entity == null) {
      throw new BizException(CommonErrorCode.COMMON_4040, "权限决策记录不存在");
    }
    if (PermissionDecisionSource.VOIDED.name().equals(entity.getSource())
        || PermissionDecisionSource.TIMEOUT.name().equals(entity.getSource())) {
      throw new BizException(TeamsErrorCode.TODO_4221, "该权限待办已作废或已过期");
    }
    if (entity.getDecision() != null && !entity.getDecision().isBlank()) {
      throw new BizException(
          TeamsErrorCode.TODO_4091, "该权限待办已被处理", Map.of("decision", entity.getDecision()));
    }

    PermissionDecisionValue parsedDecision = PermissionDecisionValue.parse(decision);
    String normalizedHint = AgentDomainRules.normalizePatternHint(patternHint);
    LocalDateTime now = LocalDateTime.now(BEIJING_ZONE);
    if (actorId == null || actorId.isBlank())
      throw new BizException(CommonErrorCode.COMMON_4000, "人工决定人不能为空");

    entity.setDecision(parsedDecision.name());
    entity.setSource(PermissionDecisionSource.HUMAN.name());
    entity.setDecidedBy(actorId);
    entity.setDecidedAt(now);
    if (normalizedHint != null) {
      entity.setPatternHint(normalizedHint);
    }
    decisionMapper.updateById(entity);

    if (rememberInSession || parsedDecision.isAlways()) {
      String effectivePattern = normalizedHint != null ? normalizedHint : entity.getPatternHint();
      SessionPermissionRuleEntity ruleEntity = new SessionPermissionRuleEntity();
      ruleEntity.setId(IdGenerator.nextId());
      ruleEntity.setMemberSessionId(entity.getMemberSessionId());
      ruleEntity.setToolKind(entity.getToolKind());
      ruleEntity.setPattern(effectivePattern);
      ruleEntity.setDecision(parsedDecision.toSessionRuleDecision().name());
      ruleEntity.setSourceTodoId(entity.getTodoId());
      sessionRuleMapper.insert(ruleEntity);
    }

    if (entity.getDecision() != null)
      publisher.publishEvent(
          new com.cimi.teams.agent.api.PermissionDecided(
              entity.getId(),
              entity.getActivationId(),
              entity.getDecision(),
              entity.getSource(),
              entity.getDecidedBy()));
    return toDecisionDto(entity);
  }

  @Override
  @Transactional(rollbackFor = Exception.class)
  public int voidOpenDecisionsByActivation(String activationId) {
    if (activationId == null || activationId.isBlank()) {
      throw new BizException(CommonErrorCode.COMMON_4000, "activationId 不能为空");
    }
    LocalDateTime now = LocalDateTime.now(BEIJING_ZONE);
    UpdateWrapper<PermissionDecisionEntity> wrapper =
        new UpdateWrapper<PermissionDecisionEntity>()
            .eq(COL_ACTIVATION_ID, activationId)
            .isNull(COL_DECISION)
            .ne(COL_SOURCE, PermissionDecisionSource.VOIDED.name())
            .set(COL_SOURCE, PermissionDecisionSource.VOIDED.name())
            .set(COL_DECIDED_AT, now);
    return decisionMapper.update(null, wrapper);
  }

  @Override
  public Optional<PermissionDecisionDto> getDecisionByTodoId(String todoId) {
    if (todoId == null || todoId.isBlank()) {
      return Optional.empty();
    }
    PermissionDecisionEntity entity =
        decisionMapper.selectOne(
            new LambdaQueryWrapper<PermissionDecisionEntity>()
                .eq(PermissionDecisionEntity::getTodoId, todoId));
    return Optional.ofNullable(entity).map(this::toDecisionDto);
  }

  @Override
  public List<PermissionDecisionDto> decisionsForActivation(String activationId) {
    return decisionMapper
        .selectList(
            new LambdaQueryWrapper<PermissionDecisionEntity>()
                .eq(PermissionDecisionEntity::getActivationId, activationId)
                .orderByAsc(PermissionDecisionEntity::getRequestedAt))
        .stream()
        .map(this::toDecisionDto)
        .toList();
  }

  // ==================== 执行提供方管理 (AG-062) ====================

  /**
   * 查询全部执行提供方列表与能力声明（AG-062）。
   *
   * @return 执行提供方列表
   */
  public List<AgentProviderDto> listProviders() {
    List<AgentProviderEntity> entities =
        providerMapper.selectList(
            new LambdaQueryWrapper<AgentProviderEntity>().orderByAsc(AgentProviderEntity::getCode));
    return entities.stream().map(this::toProviderDto).toList();
  }

  /**
   * 修改执行提供方状态与配置（AG-062）。
   *
   * @param code 提供方编码
   * @param status 新状态（可选）
   * @param configJson 新配置 JSON（可选）
   * @param expectedVersion 期望版本号（可选）
   * @return 更新后的执行提供方 DTO
   */
  @Transactional(rollbackFor = Exception.class)
  public AgentProviderDto updateProvider(
      String code, String status, String configJson, Integer expectedVersion) {
    AgentProviderType providerType = AgentProviderType.parse(code);
    AgentProviderEntity entity =
        providerMapper.selectOne(
            new LambdaQueryWrapper<AgentProviderEntity>()
                .eq(AgentProviderEntity::getCode, providerType.name()));
    if (entity == null) {
      throw new BizException(CommonErrorCode.COMMON_4040, "执行提供方不存在: " + providerType.name());
    }
    AgentDomainRules.verifyExpectedVersion(expectedVersion, entity.getVersion());

    if (status != null && !status.isBlank()) {
      entity.setStatus(AgentProfileStatus.parse(status).name());
    }
    if (configJson != null) {
      validateJsonSyntax(configJson, "提供方配置 JSON 格式不合法");
      entity.setConfig(configJson);
    }
    int updated = providerMapper.updateById(entity);
    if (updated == 0) {
      throw new BizException(CommonErrorCode.COMMON_4090, "版本冲突，请刷新后重试");
    }
    return toProviderDto(entity);
  }

  // ==================== Agent 定义与策略管理 (AG-060 / AG-061 / AD-006) ====================

  /**
   * 按状态与关键词查询 Agent 定义列表（普通用户仅可见 {@code ACTIVE} 白名单）。
   *
   * @param status 可选状态筛选
   * @param keyword 可选名称/描述关键词
   * @param includeDisabled 是否允许查看已停用定义（仅管理员为 {@code true}）
   * @return Agent 定义列表
   */
  public List<AgentProfileDto> listProfiles(
      String status, String keyword, boolean includeDisabled) {
    return listProfiles(status, keyword, includeDisabled, null, null);
  }

  public List<AgentProfileDto> listProfiles(
      String status, String keyword, boolean includeDisabled, String projectId, String userId) {
    LambdaQueryWrapper<AgentDefinitionEntity> query =
        new LambdaQueryWrapper<AgentDefinitionEntity>()
            .orderByDesc(AgentDefinitionEntity::getCreateTime);

    if (projectId == null) {
      query.isNull(AgentDefinitionEntity::getProjectId);
    } else {
      query
          .eq(AgentDefinitionEntity::getProjectId, projectId)
          .and(
              q ->
                  q.isNull(AgentDefinitionEntity::getPrivateUserId)
                      .or()
                      .eq(AgentDefinitionEntity::getPrivateUserId, userId));
    }

    if (!includeDisabled) {
      query.eq(AgentDefinitionEntity::getStatus, AgentProfileStatus.ACTIVE.name());
    } else if (status != null && !status.isBlank()) {
      query.eq(AgentDefinitionEntity::getStatus, AgentProfileStatus.parse(status).name());
    }

    List<AgentDefinitionEntity> defs = definitionMapper.selectList(query);
    if (keyword != null && !keyword.isBlank()) {
      String lower = keyword.trim().toLowerCase(Locale.ROOT);
      defs =
          defs.stream()
              .filter(
                  d ->
                      (d.getName() != null && d.getName().toLowerCase(Locale.ROOT).contains(lower))
                          || (d.getDescription() != null
                              && d.getDescription().toLowerCase(Locale.ROOT).contains(lower)))
              .toList();
    }
    return assembleProfileDtos(defs);
  }

  /**
   * 查询单个 Agent 定义详情（含当前版本配置）。
   *
   * @param id Agent 定义 ID
   * @param includeDisabled 是否允许查看已停用定义
   * @return Agent 详情 DTO
   */
  public AgentProfileDto getProfile(String id, boolean includeDisabled) {
    AgentDefinitionEntity def = requireDefinition(id);
    if (!includeDisabled && !AgentProfileStatus.ACTIVE.name().equals(def.getStatus())) {
      throw new BizException(CommonErrorCode.COMMON_4040, "Agent 定义不存在");
    }
    AgentDefinitionVersionEntity version =
        findVersionEntity(def.getId(), def.getCurrentVersionNo());
    return toProfileDto(def, version);
  }

  /**
   * 新建 Agent 定义并同步生成版本 1（AG-060）。
   *
   * @param command 新建命令
   * @return 新建后的 Agent 详情 DTO
   */
  @Transactional(rollbackFor = Exception.class)
  public AgentProfileDto createProfile(CreateAgentProfileCommand command) {
    return createProfile(command, null);
  }

  @Transactional(rollbackFor = Exception.class)
  public AgentProfileDto createProfile(
      CreateAgentProfileCommand command, AgentProfileDto.Scope scope) {
    if (command == null) {
      throw new BizException(CommonErrorCode.COMMON_4000, "创建 Agent 参数不能为空");
    }
    String validatedName = AgentDomainRules.validateName(command.name());
    AgentProviderType providerType = AgentProviderType.parse(command.providerCode());
    String validatedModel = AgentDomainRules.validateModel(command.model());
    String validatedInstructions = AgentDomainRules.validateInstructions(command.instructions());

    requireActiveProvider(providerType.name());
    ensureUniqueName(validatedName, null, scope);

    String policyJson =
        (command.toolPolicyJson() == null || command.toolPolicyJson().isBlank())
            ? DEFAULT_TOOL_POLICY_JSON
            : command.toolPolicyJson();
    parseToolPolicy(policyJson);

    String extraMcpJson =
        (command.extraMcpServersJson() == null || command.extraMcpServersJson().isBlank())
            ? DEFAULT_EXTRA_MCP_JSON
            : command.extraMcpServersJson();
    validateJsonSyntax(extraMcpJson, "extraMcpServers JSON 格式不合法");

    String limitsJson =
        (command.limitsJson() == null || command.limitsJson().isBlank())
            ? DEFAULT_LIMITS_JSON
            : command.limitsJson();
    validateJsonSyntax(limitsJson, "limits JSON 格式不合法");

    AgentDefinitionEntity def = new AgentDefinitionEntity();
    if (scope != null) {
      def.setProjectId(scope.projectId());
      def.setClientKey(scope.clientKey());
      def.setPrivateUserId(scope.privateUserId());
    }
    def.setId(IdGenerator.nextId());
    def.setName(validatedName);
    def.setDescription(command.description());
    def.setAvatarUrl(command.avatarUrl());
    def.setProviderCode(providerType.name());
    def.setStatus(AgentProfileStatus.ACTIVE.name());
    def.setCurrentVersionNo(1);
    def.setVersion(0);
    definitionMapper.insert(def);

    AgentDefinitionVersionEntity v1 = new AgentDefinitionVersionEntity();
    v1.setId(IdGenerator.nextId());
    v1.setDefinitionId(def.getId());
    v1.setVersionNo(1);
    v1.setModel(validatedModel);
    v1.setInstructions(validatedInstructions);
    v1.setToolPolicy(policyJson);
    v1.setExtraMcpServers(extraMcpJson);
    v1.setLimits(limitsJson);
    v1.setAutoPostOutput(command.autoPostOutput() == null || command.autoPostOutput());
    v1.setChangeNote("初始版本");
    versionMapper.insert(v1);

    return toProfileDto(def, v1);
  }

  /**
   * 修改 Agent 定义基础元数据（名称、描述、头像，AG-060）。
   *
   * @param id Agent 定义 ID
   * @param command 更新命令
   * @return 更新后的 Agent 详情 DTO
   */
  @Transactional(rollbackFor = Exception.class)
  public AgentProfileDto updateProfileMetadata(String id, UpdateAgentProfileCommand command) {
    if (command == null) {
      throw new BizException(CommonErrorCode.COMMON_4000, "更新参数不能为空");
    }
    AgentDefinitionEntity def = requireDefinition(id);
    AgentDomainRules.verifyExpectedVersion(command.expectedVersion(), def.getVersion());

    if (command.name() != null) {
      String validatedName = AgentDomainRules.validateName(command.name());
      if (!validatedName.equals(def.getName())) {
        ensureUniqueName(validatedName, def.getId(), scopeOf(def));
      }
      def.setName(validatedName);
    }
    if (command.description() != null) {
      def.setDescription(command.description());
    }
    if (command.avatarUrl() != null) {
      def.setAvatarUrl(command.avatarUrl());
    }

    int updated = definitionMapper.updateById(def);
    if (updated == 0) {
      throw new BizException(CommonErrorCode.COMMON_4090, "版本冲突，请刷新后重试");
    }
    AgentDefinitionVersionEntity currentVersion =
        findVersionEntity(def.getId(), def.getCurrentVersionNo());
    changed(def);
    return toProfileDto(def, currentVersion);
  }

  /**
   * 发布 Agent 定义新配置版本（AG-061，旧版本不可变）。
   *
   * @param id Agent 定义 ID
   * @param command 新版本命令
   * @return 更新后的 Agent 详情 DTO
   */
  @Transactional(rollbackFor = Exception.class)
  public AgentProfileDto createNewVersion(String id, CreateAgentVersionCommand command) {
    if (command == null) {
      throw new BizException(CommonErrorCode.COMMON_4000, "新版本配置不能为空");
    }
    AgentDefinitionEntity def = requireDefinition(id);
    AgentDomainRules.verifyExpectedVersion(command.expectedVersion(), def.getVersion());

    String validatedModel = AgentDomainRules.validateModel(command.model());
    String validatedInstructions = AgentDomainRules.validateInstructions(command.instructions());
    String changeNote = AgentDomainRules.validateChangeNote(command.changeNote());

    String policyJson =
        (command.toolPolicyJson() == null || command.toolPolicyJson().isBlank())
            ? DEFAULT_TOOL_POLICY_JSON
            : command.toolPolicyJson();
    parseToolPolicy(policyJson);

    String extraMcpJson =
        (command.extraMcpServersJson() == null || command.extraMcpServersJson().isBlank())
            ? DEFAULT_EXTRA_MCP_JSON
            : command.extraMcpServersJson();
    validateJsonSyntax(extraMcpJson, "extraMcpServers JSON 格式不合法");

    String limitsJson =
        (command.limitsJson() == null || command.limitsJson().isBlank())
            ? DEFAULT_LIMITS_JSON
            : command.limitsJson();
    validateJsonSyntax(limitsJson, "limits JSON 格式不合法");

    int nextVersionNo = def.getCurrentVersionNo() + 1;
    AgentDefinitionVersionEntity newVer = new AgentDefinitionVersionEntity();
    newVer.setId(IdGenerator.nextId());
    newVer.setDefinitionId(def.getId());
    newVer.setVersionNo(nextVersionNo);
    newVer.setModel(validatedModel);
    newVer.setInstructions(validatedInstructions);
    newVer.setToolPolicy(policyJson);
    newVer.setExtraMcpServers(extraMcpJson);
    newVer.setLimits(limitsJson);
    newVer.setAutoPostOutput(command.autoPostOutput() == null || command.autoPostOutput());
    newVer.setChangeNote(changeNote);
    versionMapper.insert(newVer);

    def.setCurrentVersionNo(nextVersionNo);
    int updated = definitionMapper.updateById(def);
    if (updated == 0) {
      throw new BizException(CommonErrorCode.COMMON_4090, "版本冲突，请刷新后重试");
    }
    changed(def);
    return toProfileDto(def, newVer);
  }

  /**
   * 查询指定 Agent 定义的当前工具权限策略 JSON。
   *
   * @param id Agent 定义 ID
   * @return 工具权限策略 JSON 字符串
   */
  public String getToolPolicyJson(String id) {
    AgentDefinitionEntity def = requireDefinition(id);
    AgentDefinitionVersionEntity version =
        findVersionEntity(def.getId(), def.getCurrentVersionNo());
    return version == null ? DEFAULT_TOOL_POLICY_JSON : version.getToolPolicy();
  }

  /**
   * 更新指定 Agent 定义的工具权限策略（自动生成不可变新版本）。
   *
   * @param id Agent 定义 ID
   * @param toolPolicyJson 新的工具权限策略 JSON
   * @param changeNote 变更说明（可选）
   * @param expectedVersion 期望版本号（可选）
   * @return 更新后的 Agent 详情 DTO
   */
  @Transactional(rollbackFor = Exception.class)
  public AgentProfileDto updateToolPolicy(
      String id, String toolPolicyJson, String changeNote, Integer expectedVersion) {
    if (toolPolicyJson == null || toolPolicyJson.isBlank()) {
      throw new BizException(CommonErrorCode.COMMON_4000, "工具权限策略 JSON 不能为空");
    }
    parseToolPolicy(toolPolicyJson);

    AgentDefinitionEntity def = requireDefinition(id);
    AgentDefinitionVersionEntity current =
        findVersionEntity(def.getId(), def.getCurrentVersionNo());
    if (current == null) {
      throw new BizException(CommonErrorCode.COMMON_4040, "Agent 当前版本不存在");
    }

    CreateAgentVersionCommand versionCommand =
        new CreateAgentVersionCommand(
            current.getModel(),
            current.getInstructions(),
            toolPolicyJson,
            current.getExtraMcpServers(),
            current.getLimits(),
            current.getAutoPostOutput(),
            (changeNote == null || changeNote.isBlank()) ? "更新工具权限策略" : changeNote,
            expectedVersion);
    return createNewVersion(id, versionCommand);
  }

  /**
   * 查询 Agent 定义的全部历史版本（按版本号倒序，AG-061）。
   *
   * @param id Agent 定义 ID
   * @return 历史版本列表
   */
  public List<AgentVersionDto> listVersions(String id) {
    requireDefinition(id);
    List<AgentDefinitionVersionEntity> versions =
        versionMapper.selectList(
            new LambdaQueryWrapper<AgentDefinitionVersionEntity>()
                .eq(AgentDefinitionVersionEntity::getDefinitionId, id)
                .orderByDesc(AgentDefinitionVersionEntity::getVersionNo));
    return versions.stream().map(this::toVersionDto).toList();
  }

  /**
   * 复制已有 Agent 定义为新定义（版本从 1 开始，AG-060）。
   *
   * @param sourceId 源 Agent 定义 ID
   * @param newName 新 Agent 名称（为空时默认追加 {@code -副本}）
   * @return 新建后的 Agent 详情 DTO
   */
  @Transactional(rollbackFor = Exception.class)
  public AgentProfileDto copyProfile(String sourceId, String newName) {
    AgentDefinitionEntity source = requireDefinition(sourceId);
    AgentDefinitionVersionEntity sourceVersion =
        findVersionEntity(source.getId(), source.getCurrentVersionNo());
    if (sourceVersion == null) {
      throw new BizException(CommonErrorCode.COMMON_4040, "源 Agent 当前版本不存在");
    }
    String targetName = (newName == null || newName.isBlank()) ? source.getName() + "-副本" : newName;
    CreateAgentProfileCommand cmd =
        new CreateAgentProfileCommand(
            targetName,
            source.getDescription(),
            source.getAvatarUrl(),
            source.getProviderCode(),
            sourceVersion.getModel(),
            sourceVersion.getInstructions(),
            sourceVersion.getToolPolicy(),
            sourceVersion.getExtraMcpServers(),
            sourceVersion.getLimits(),
            sourceVersion.getAutoPostOutput());
    return createProfile(cmd);
  }

  /**
   * 启用或停用 Agent 定义（AG-060）。
   *
   * @param id Agent 定义 ID
   * @param targetStatus 目标状态（{@link AgentProfileStatus#ACTIVE} 或 {@link
   *     AgentProfileStatus#DISABLED}）
   * @return 更新后的 Agent 详情 DTO
   */
  @Transactional(rollbackFor = Exception.class)
  public AgentProfileDto setProfileStatus(String id, AgentProfileStatus targetStatus) {
    if (targetStatus == null) {
      throw new BizException(CommonErrorCode.COMMON_4000, "目标状态不能为空");
    }
    AgentDefinitionEntity def = requireDefinition(id);
    if (targetStatus.name().equals(def.getStatus())) return getProfile(id, true);
    def.setStatus(targetStatus.name());
    if (definitionMapper.updateById(def) != 1) throw new BizException(CommonErrorCode.COMMON_4090);
    AgentDefinitionVersionEntity current =
        findVersionEntity(def.getId(), def.getCurrentVersionNo());
    changed(def);
    return toProfileDto(def, current);
  }

  // ==================== 会话级权限规则管理 (AG-066) ====================

  /**
   * 查询指定成员会话下当前有效的记住规则列表（AG-066）。
   *
   * @param memberSessionId 成员会话 ID
   * @return 有效会话级权限规则列表
   */
  public List<SessionPermissionRuleDto> listSessionRules(String memberSessionId) {
    if (memberSessionId == null || memberSessionId.isBlank()) {
      throw new BizException(CommonErrorCode.COMMON_4000, "memberSessionId 不能为空");
    }
    List<SessionPermissionRuleEntity> entities =
        sessionRuleMapper.selectList(
            new LambdaQueryWrapper<SessionPermissionRuleEntity>()
                .eq(SessionPermissionRuleEntity::getMemberSessionId, memberSessionId)
                .isNull(SessionPermissionRuleEntity::getRevokedAt)
                .orderByDesc(SessionPermissionRuleEntity::getCreateTime));
    return entities.stream().map(this::toSessionRuleDto).toList();
  }

  /**
   * 撤销指定的会话级权限规则（AG-066）。
   *
   * @param ruleId 规则 ID
   * @param revokedBy 撤销操作人用户 ID
   * @return 撤销后的规则 DTO
   */
  @Transactional(rollbackFor = Exception.class)
  public SessionPermissionRuleDto revokeSessionRule(String ruleId, String revokedBy) {
    if (ruleId == null || ruleId.isBlank()) {
      throw new BizException(CommonErrorCode.COMMON_4000, "规则 ID 不能为空");
    }
    SessionPermissionRuleEntity entity = sessionRuleMapper.selectById(ruleId);
    if (entity == null) {
      throw new BizException(CommonErrorCode.COMMON_4040, "会话级权限规则不存在");
    }
    if (entity.getRevokedAt() == null) {
      entity.setRevokedAt(LocalDateTime.now(BEIJING_ZONE));
      entity.setRevokedBy(
          (revokedBy == null || revokedBy.isBlank()) ? resolveCurrentActorId() : revokedBy);
      sessionRuleMapper.updateById(entity);
    }
    return toSessionRuleDto(entity);
  }

  // ==================== 内部辅助方法 ====================

  /**
   * 解析 {@code tool_policy} JSON 为领域 {@link ToolPolicy} 对象并校验合法性。
   *
   * @param toolPolicyJson 策略 JSON 字符串
   * @return 解析后的领域策略对象
   */
  ToolPolicy parseToolPolicy(String toolPolicyJson) {
    if (toolPolicyJson == null || toolPolicyJson.isBlank()) {
      return ToolPolicy.defaultAsk();
    }
    try {
      JsonNode root = objectMapper.readTree(toolPolicyJson);
      if (root == null || !root.isObject()) {
        throw new BizException(CommonErrorCode.COMMON_4000, "toolPolicy 必须为 JSON 对象");
      }
      PermissionAction defaultAction = PermissionAction.ASK;
      JsonNode defaultNode = root.get(JSON_FIELD_DEFAULT);
      if (defaultNode != null && !defaultNode.isNull()) {
        defaultAction = PermissionAction.parse(defaultNode.asString());
      }
      List<ToolPolicyRule> rules = new ArrayList<>();
      JsonNode rulesNode = root.get(JSON_FIELD_RULES);
      if (rulesNode != null && !rulesNode.isNull()) {
        if (!rulesNode.isArray()) {
          throw new BizException(CommonErrorCode.COMMON_4000, "toolPolicy.rules 必须为 JSON 数组");
        }
        for (JsonNode item : rulesNode) {
          JsonNode toolNode = item.get(JSON_FIELD_TOOL);
          JsonNode decisionNode = item.get(JSON_FIELD_DECISION);
          if (toolNode == null
              || toolNode.isNull()
              || decisionNode == null
              || decisionNode.isNull()) {
            throw new BizException(
                CommonErrorCode.COMMON_4000, "toolPolicy.rules 每条规则必须包含 tool 与 decision");
          }
          JsonNode patternNode = item.get(JSON_FIELD_PATTERN);
          String pattern =
              (patternNode == null || patternNode.isNull()) ? null : patternNode.asString();
          rules.add(
              new ToolPolicyRule(
                  toolNode.asString(), pattern, PermissionAction.parse(decisionNode.asString())));
        }
      }
      return new ToolPolicy(defaultAction, rules);
    } catch (BizException ex) {
      throw ex;
    } catch (JacksonException ex) {
      throw new BizException(
          CommonErrorCode.COMMON_4000, "toolPolicy JSON 解析失败: " + ex.getMessage());
    }
  }

  private void validateJsonSyntax(String json, String errorMessage) {
    try {
      objectMapper.readTree(json);
    } catch (JacksonException ex) {
      throw new BizException(CommonErrorCode.COMMON_4000, errorMessage);
    }
  }

  private void validateEvaluateCommand(EvaluatePermissionCommand command) {
    if (command == null) {
      throw new BizException(CommonErrorCode.COMMON_4000, "权限评估请求不能为空");
    }
    if (command.argsDigest() != null
        && command.argsDigest().length() > AgentDomainRules.ARGS_DIGEST_MAX_LENGTH)
      throw new BizException(CommonErrorCode.COMMON_4000, "工具参数摘要过长");
    if (command.agentDefinitionId() == null || command.agentDefinitionId().isBlank()) {
      throw new BizException(CommonErrorCode.COMMON_4000, "agentDefinitionId 不能为空");
    }
    if (command.activationId() == null || command.activationId().isBlank()) {
      throw new BizException(CommonErrorCode.COMMON_4000, "activationId 不能为空");
    }
    if (command.memberSessionId() == null || command.memberSessionId().isBlank()) {
      throw new BizException(CommonErrorCode.COMMON_4000, "memberSessionId 不能为空");
    }
    if (command.toolCallId() == null || command.toolCallId().isBlank()) {
      throw new BizException(CommonErrorCode.COMMON_4000, "toolCallId 不能为空");
    }
    if (command.toolKind() == null || command.toolKind().isBlank()) {
      throw new BizException(CommonErrorCode.COMMON_4000, "toolKind 不能为空");
    }
  }

  private String resolveMatchTarget(EvaluatePermissionCommand command) {
    if (command.argsDigest() != null && !command.argsDigest().isBlank()) {
      return command.argsDigest();
    }
    if (command.rulePatternHint() != null && !command.rulePatternHint().isBlank()) {
      return command.rulePatternHint();
    }
    return command.toolTitle() == null ? "" : command.toolTitle();
  }

  private List<SessionPermissionRule> toDomainSessionRules(
      List<SessionPermissionRuleEntity> entities) {
    if (entities == null || entities.isEmpty()) {
      return List.of();
    }
    List<SessionPermissionRule> rules = new ArrayList<>(entities.size());
    for (SessionPermissionRuleEntity e : entities) {
      PermissionDecisionValue val = PermissionDecisionValue.parse(e.getDecision());
      if (val.isAlways()) {
        rules.add(new SessionPermissionRule(e.getToolKind(), e.getPattern(), val));
      }
    }
    return rules;
  }

  private AgentDefinitionEntity requireDefinition(String id) {
    if (id == null || id.isBlank()) {
      throw new BizException(CommonErrorCode.COMMON_4000, "Agent 定义 ID 不能为空");
    }
    AgentDefinitionEntity def = definitionMapper.selectById(id);
    if (def == null) {
      throw new BizException(CommonErrorCode.COMMON_4040, "Agent 定义不存在");
    }
    return def;
  }

  private void requireActiveProvider(String providerCode) {
    AgentProviderEntity provider =
        providerMapper.selectOne(
            new LambdaQueryWrapper<AgentProviderEntity>()
                .eq(AgentProviderEntity::getCode, providerCode));
    if (provider == null) {
      throw new BizException(CommonErrorCode.COMMON_4040, "执行提供方不存在: " + providerCode);
    }
    if (!AgentProfileStatus.ACTIVE.name().equals(provider.getStatus())) {
      throw new BizException(CommonErrorCode.COMMON_4221, "执行提供方未启用: " + providerCode);
    }
  }

  public AgentProfileDto.Scope scope(String id) {
    return scopeOf(requireDefinition(id));
  }

  private static AgentProfileDto.Scope scopeOf(AgentDefinitionEntity def) {
    return def.getProjectId() == null
        ? null
        : new AgentProfileDto.Scope(def.getProjectId(), def.getClientKey(), def.getPrivateUserId());
  }

  private void ensureUniqueName(String name, String excludeId, AgentProfileDto.Scope scope) {
    LambdaQueryWrapper<AgentDefinitionEntity> query =
        new LambdaQueryWrapper<AgentDefinitionEntity>().eq(AgentDefinitionEntity::getName, name);
    if (scope == null) query.isNull(AgentDefinitionEntity::getProjectId);
    else {
      query.eq(AgentDefinitionEntity::getProjectId, scope.projectId());
      if (scope.privateUserId() == null) query.isNull(AgentDefinitionEntity::getPrivateUserId);
      else query.eq(AgentDefinitionEntity::getPrivateUserId, scope.privateUserId());
    }
    if (excludeId != null) {
      query.ne(AgentDefinitionEntity::getId, excludeId);
    }
    Long count = definitionMapper.selectCount(query);
    if (count != null && count > 0) {
      throw new BizException(CommonErrorCode.COMMON_4091, "Agent 名称已存在: " + name);
    }
  }

  private AgentDefinitionVersionEntity findVersionEntity(String definitionId, int versionNo) {
    return versionMapper.selectOne(
        new LambdaQueryWrapper<AgentDefinitionVersionEntity>()
            .eq(AgentDefinitionVersionEntity::getDefinitionId, definitionId)
            .eq(AgentDefinitionVersionEntity::getVersionNo, versionNo));
  }

  private List<AgentProfileDto> assembleProfileDtos(List<AgentDefinitionEntity> defs) {
    if (defs == null || defs.isEmpty()) {
      return List.of();
    }
    List<String> defIds = defs.stream().map(AgentDefinitionEntity::getId).toList();
    List<AgentDefinitionVersionEntity> versions =
        versionMapper.selectList(
            new LambdaQueryWrapper<AgentDefinitionVersionEntity>()
                .in(AgentDefinitionVersionEntity::getDefinitionId, defIds));
    Map<String, AgentDefinitionVersionEntity> versionIndex = new HashMap<>();
    if (versions != null) {
      for (AgentDefinitionVersionEntity v : versions) {
        versionIndex.put(v.getDefinitionId() + "#" + v.getVersionNo(), v);
      }
    }
    List<AgentProfileDto> result = new ArrayList<>(defs.size());
    for (AgentDefinitionEntity def : defs) {
      AgentDefinitionVersionEntity ver =
          versionIndex.get(def.getId() + "#" + def.getCurrentVersionNo());
      result.add(toProfileDto(def, ver));
    }
    return result;
  }

  private AgentProfileDto toProfileDto(
      AgentDefinitionEntity def, AgentDefinitionVersionEntity ver) {
    int currentVersionNo = def.getCurrentVersionNo() == null ? 1 : def.getCurrentVersionNo();
    int optVersion = def.getVersion() == null ? 0 : def.getVersion();
    return new AgentProfileDto(
        def.getId(),
        def.getName(),
        def.getDescription(),
        def.getAvatarUrl(),
        def.getProviderCode(),
        def.getStatus(),
        currentVersionNo,
        optVersion,
        ver == null ? null : ver.getModel(),
        ver == null ? null : ver.getInstructions(),
        ver == null ? DEFAULT_TOOL_POLICY_JSON : ver.getToolPolicy(),
        ver == null ? DEFAULT_EXTRA_MCP_JSON : ver.getExtraMcpServers(),
        ver == null ? DEFAULT_LIMITS_JSON : ver.getLimits(),
        ver == null || !Boolean.FALSE.equals(ver.getAutoPostOutput()),
        def.getCreateTime(),
        def.getUpdateTime(),
        scopeOf(def));
  }

  private AgentVersionDto toVersionDto(AgentDefinitionVersionEntity v) {
    return new AgentVersionDto(
        v.getId(),
        v.getDefinitionId(),
        v.getVersionNo() == null ? 1 : v.getVersionNo(),
        v.getModel(),
        v.getInstructions(),
        v.getToolPolicy(),
        v.getExtraMcpServers(),
        v.getLimits(),
        !Boolean.FALSE.equals(v.getAutoPostOutput()),
        v.getChangeNote(),
        v.getCreateTime());
  }

  private AgentProviderDto toProviderDto(AgentProviderEntity p) {
    return new AgentProviderDto(
        p.getId(),
        p.getCode(),
        p.getName(),
        p.getStatus(),
        p.getCapabilities(),
        p.getConfig(),
        p.getVersion() == null ? 0 : p.getVersion());
  }

  private PermissionDecisionDto toDecisionDto(PermissionDecisionEntity e) {
    boolean isDecided =
        (e.getDecision() != null && !e.getDecision().isBlank())
            || PermissionDecisionSource.VOIDED.name().equals(e.getSource())
            || PermissionDecisionSource.TIMEOUT.name().equals(e.getSource());
    PermissionDecisionStatus status =
        isDecided ? PermissionDecisionStatus.DECIDED : PermissionDecisionStatus.PENDING;
    return new PermissionDecisionDto(
        e.getId(),
        e.getActivationId(),
        e.getMemberSessionId(),
        e.getToolCallId(),
        e.getToolKind(),
        e.getToolTitle(),
        e.getArgsDigest(),
        e.getPatternHint(),
        status.name(),
        e.getDecision(),
        e.getSource(),
        e.getTodoId(),
        e.getDecidedBy(),
        e.getRequestedAt(),
        e.getDecidedAt());
  }

  private SessionPermissionRuleDto toSessionRuleDto(SessionPermissionRuleEntity e) {
    return new SessionPermissionRuleDto(
        e.getId(),
        e.getMemberSessionId(),
        e.getToolKind(),
        e.getPattern(),
        e.getDecision(),
        e.getSourceTodoId(),
        e.getRevokedAt(),
        e.getRevokedBy(),
        e.getCreateTime());
  }

  private String resolveCurrentActorId() {
    return RequestContextHolder.get()
        .map(RequestContext::actorId)
        .filter(id -> !id.isBlank())
        .orElse(SYSTEM_ACTOR);
  }
}
