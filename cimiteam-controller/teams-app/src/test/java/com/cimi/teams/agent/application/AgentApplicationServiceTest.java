package com.cimi.teams.agent.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.cimi.teams.agent.api.AgentProfileDto;
import com.cimi.teams.agent.api.EvaluatePermissionCommand;
import com.cimi.teams.agent.api.PermissionDecisionDto;
import com.cimi.teams.agent.domain.AgentProfileStatus;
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
import com.cimi.teams.platform.core.error.BizException;
import com.cimi.teams.platform.core.error.TeamsErrorCode;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

/** {@link AgentApplicationService} 核心用例单元测试（白名单过滤、权限评估落库、记住规则、终态作废 VOIDED）。 */
class AgentApplicationServiceTest {

  private AgentProviderMapper providerMapper;
  private AgentDefinitionMapper definitionMapper;
  private AgentDefinitionVersionMapper versionMapper;
  private SessionPermissionRuleMapper sessionRuleMapper;
  private PermissionDecisionMapper decisionMapper;
  private ObjectMapper objectMapper;
  private AgentApplicationService service;

  @BeforeEach
  void setUp() {
    providerMapper = mock(AgentProviderMapper.class);
    definitionMapper = mock(AgentDefinitionMapper.class);
    versionMapper = mock(AgentDefinitionVersionMapper.class);
    sessionRuleMapper = mock(SessionPermissionRuleMapper.class);
    decisionMapper = mock(PermissionDecisionMapper.class);
    objectMapper = JsonMapper.builder().build();
    service =
        new AgentApplicationService(
            providerMapper,
            definitionMapper,
            versionMapper,
            sessionRuleMapper,
            decisionMapper,
            objectMapper);
    service.setApplicationEventPublisher(event -> {});
  }

  @Test
  void findActiveProfileFiltersOutDisabledDefinitions() {
    AgentDefinitionEntity disabled = sampleDefinition("def1", "Java 工程师", "DISABLED", 1);
    when(definitionMapper.selectById("def1")).thenReturn(disabled);

    assertThat(service.findActiveProfile("def1")).isEmpty();

    AgentDefinitionEntity active = sampleDefinition("def2", "前端工程师", "ACTIVE", 2);
    AgentDefinitionVersionEntity v2 =
        sampleVersion("ver2", "def2", 2, "{\"default\":\"ask\",\"rules\":[]}");
    when(definitionMapper.selectById("def2")).thenReturn(active);
    when(versionMapper.selectOne(any())).thenReturn(v2);

    Optional<AgentProfileDto> found = service.findActiveProfile("def2");
    assertThat(found).isPresent();
    assertThat(found.get().name()).isEqualTo("前端工程师");
    assertThat(found.get().currentVersionNo()).isEqualTo(2);
  }

  @Test
  void listActiveProfilesReturnsOnlyActiveWhitelist() {
    AgentDefinitionEntity active = sampleDefinition("def1", "Java 工程师", "ACTIVE", 1);
    AgentDefinitionVersionEntity v1 =
        sampleVersion("ver1", "def1", 1, "{\"default\":\"ask\",\"rules\":[]}");
    when(definitionMapper.selectList(any())).thenReturn(List.of(active));
    when(versionMapper.selectList(any())).thenReturn(List.of(v1));

    List<AgentProfileDto> list = service.listActiveProfiles();
    assertThat(list).hasSize(1);
    assertThat(list.get(0).status()).isEqualTo("ACTIVE");
  }

  @Test
  void createProfilePersistsDefinitionAndVersionOne() {
    AgentProviderEntity provider = new AgentProviderEntity();
    provider.setId("p1");
    provider.setCode("OPENCODE_ACP");
    provider.setStatus("ACTIVE");
    when(providerMapper.selectOne(any())).thenReturn(provider);
    when(definitionMapper.selectCount(any())).thenReturn(0L);
    when(definitionMapper.insert(any(AgentDefinitionEntity.class))).thenReturn(1);
    when(versionMapper.insert(any(AgentDefinitionVersionEntity.class))).thenReturn(1);

    CreateAgentProfileCommand command =
        new CreateAgentProfileCommand(
            "Java 工程师",
            "负责后端开发",
            null,
            "OPENCODE_ACP",
            "gateway/claude-sonnet",
            "你是 Java 工程师",
            "{\"default\":\"ask\",\"rules\":[{\"tool\":\"edit\",\"decision\":\"allow\"}]}",
            "[]",
            "{\"maxTurnSeconds\":1800,\"maxTokensPerTurn\":200000,\"maxConcurrentSessions\":10}",
            true);

    AgentProfileDto created = service.createProfile(command);
    assertThat(created.name()).isEqualTo("Java 工程师");
    assertThat(created.status()).isEqualTo("ACTIVE");
    assertThat(created.currentVersionNo()).isEqualTo(1);
    verify(definitionMapper).insert(any(AgentDefinitionEntity.class));
    verify(versionMapper).insert(any(AgentDefinitionVersionEntity.class));
  }

  @Test
  void evaluateToolPermissionPersistsPendingWithPatternHintAndSupportsIdempotency() {
    AgentDefinitionEntity active = sampleDefinition("def1", "Java 工程师", "ACTIVE", 1);
    AgentDefinitionVersionEntity v1 =
        sampleVersion(
            "ver1",
            "def1",
            1,
            "{\"default\":\"ask\",\"rules\":[{\"tool\":\"edit\",\"decision\":\"allow\"}]}");
    when(decisionMapper.selectOne(any())).thenReturn(null);
    when(definitionMapper.selectById("def1")).thenReturn(active);
    when(versionMapper.selectOne(any())).thenReturn(v1);
    when(sessionRuleMapper.selectList(any())).thenReturn(List.of());
    when(decisionMapper.insert(any(PermissionDecisionEntity.class))).thenReturn(1);

    EvaluatePermissionCommand cmd =
        new EvaluatePermissionCommand(
            "def1",
            1,
            "act-1",
            "ms-1",
            "tc-1",
            "bash",
            "Run maven test",
            "./mvnw test -pl teams-app",
            "./mvnw test*",
            "todo-1");

    PermissionDecisionDto dto = service.evaluateToolPermission(cmd);

    assertThat(dto.status()).isEqualTo("PENDING");
    assertThat(dto.decision()).isNull();
    assertThat(dto.source()).isEqualTo("HUMAN");
    assertThat(dto.patternHint()).isEqualTo("./mvnw test*");
    assertThat(dto.todoId()).isEqualTo("todo-1");

    ArgumentCaptor<PermissionDecisionEntity> captor =
        ArgumentCaptor.forClass(PermissionDecisionEntity.class);
    verify(decisionMapper).insert(captor.capture());
    assertThat(captor.getValue().getPatternHint()).isEqualTo("./mvnw test*");
    assertThat(captor.getValue().getDecision()).isNull();
  }

  @Test
  void evaluateToolPermissionUsesSessionRuleWhenAgentPolicyAsks() {
    AgentDefinitionEntity active = sampleDefinition("def1", "Java 工程师", "ACTIVE", 1);
    AgentDefinitionVersionEntity v1 =
        sampleVersion("ver1", "def1", 1, "{\"default\":\"ask\",\"rules\":[]}");
    SessionPermissionRuleEntity rule = new SessionPermissionRuleEntity();
    rule.setId("r1");
    rule.setMemberSessionId("ms-1");
    rule.setToolKind("bash");
    rule.setPattern("./mvnw test");
    rule.setDecision("ALLOW_ALWAYS");

    when(decisionMapper.selectOne(any())).thenReturn(null);
    when(definitionMapper.selectById("def1")).thenReturn(active);
    when(versionMapper.selectOne(any())).thenReturn(v1);
    when(sessionRuleMapper.selectList(any())).thenReturn(List.of(rule));
    when(decisionMapper.insert(any(PermissionDecisionEntity.class))).thenReturn(1);

    EvaluatePermissionCommand cmd =
        new EvaluatePermissionCommand(
            "def1",
            1,
            "act-1",
            "ms-1",
            "tc-2",
            "bash",
            "Run test",
            "./mvnw test -pl teams-app",
            "./mvnw test*",
            null);

    PermissionDecisionDto dto = service.evaluateToolPermission(cmd);
    assertThat(dto.status()).isEqualTo("DECIDED");
    assertThat(dto.decision()).isEqualTo("ALLOW_ALWAYS");
    assertThat(dto.source()).isEqualTo("SESSION_RULE");
    assertThat(dto.decidedAt()).isNotNull();
  }

  @Test
  void recordHumanDecisionWritesSessionRuleWhenRememberRequested() {
    PermissionDecisionEntity pending = new PermissionDecisionEntity();
    pending.setId("dec-1");
    pending.setActivationId("act-1");
    pending.setMemberSessionId("ms-1");
    pending.setToolCallId("tc-1");
    pending.setToolKind("bash");
    pending.setPatternHint("./mvnw test*");
    pending.setSource("HUMAN");
    pending.setTodoId("todo-1");
    pending.setRequestedAt(LocalDateTime.now());

    when(decisionMapper.selectById("dec-1")).thenReturn(pending);
    when(decisionMapper.updateById(any(PermissionDecisionEntity.class))).thenReturn(1);
    when(sessionRuleMapper.insert(any(SessionPermissionRuleEntity.class))).thenReturn(1);

    PermissionDecisionDto updated =
        service.recordHumanDecision("dec-1", "ALLOW_ALWAYS", true, null, "user-1");

    assertThat(updated.status()).isEqualTo("DECIDED");
    assertThat(updated.decision()).isEqualTo("ALLOW_ALWAYS");
    assertThat(updated.source()).isEqualTo("HUMAN");
    assertThat(updated.decidedBy()).isEqualTo("user-1");

    ArgumentCaptor<SessionPermissionRuleEntity> ruleCaptor =
        ArgumentCaptor.forClass(SessionPermissionRuleEntity.class);
    verify(sessionRuleMapper).insert(ruleCaptor.capture());
    assertThat(ruleCaptor.getValue().getMemberSessionId()).isEqualTo("ms-1");
    assertThat(ruleCaptor.getValue().getToolKind()).isEqualTo("bash");
    assertThat(ruleCaptor.getValue().getPattern()).isEqualTo("./mvnw test*");
    assertThat(ruleCaptor.getValue().getDecision()).isEqualTo("ALLOW_ALWAYS");
    assertThat(ruleCaptor.getValue().getSourceTodoId()).isEqualTo("todo-1");
  }

  @Test
  void recordHumanDecisionRejectsVoidedOrAlreadyDecidedRecords() {
    PermissionDecisionEntity voided = new PermissionDecisionEntity();
    voided.setId("dec-voided");
    voided.setSource("VOIDED");
    when(decisionMapper.selectById("dec-voided")).thenReturn(voided);

    assertThatThrownBy(
            () -> service.recordHumanDecision("dec-voided", "ALLOW_ONCE", false, null, "user-1"))
        .isInstanceOf(BizException.class)
        .extracting(ex -> ((BizException) ex).getErrorCode())
        .isEqualTo(TeamsErrorCode.TODO_4221);

    PermissionDecisionEntity decided = new PermissionDecisionEntity();
    decided.setId("dec-done");
    decided.setSource("HUMAN");
    decided.setDecision("ALLOW_ONCE");
    when(decisionMapper.selectById("dec-done")).thenReturn(decided);

    assertThatThrownBy(
            () -> service.recordHumanDecision("dec-done", "REJECT_ONCE", false, null, "user-1"))
        .isInstanceOf(BizException.class)
        .extracting(ex -> ((BizException) ex).getErrorCode())
        .isEqualTo(TeamsErrorCode.TODO_4091);

    verify(sessionRuleMapper, never()).insert(any(SessionPermissionRuleEntity.class));
  }

  @Test
  void voidOpenDecisionsByActivationMarksPendingRecordsVoided() {
    when(decisionMapper.update(any(), any())).thenReturn(2);

    int voided = service.voidOpenDecisionsByActivation("act-99");
    assertThat(voided).isEqualTo(2);
    verify(decisionMapper).update(any(), any());
  }

  @Test
  void getDecisionByTodoIdReturnsDecisionAndMapsStatusCorrectly() {
    PermissionDecisionEntity entity = new PermissionDecisionEntity();
    entity.setId("dec-2");
    entity.setActivationId("act-2");
    entity.setMemberSessionId("ms-2");
    entity.setToolCallId("tc-2");
    entity.setToolKind("bash");
    entity.setSource("VOIDED");
    entity.setTodoId("todo-2");
    entity.setRequestedAt(LocalDateTime.now());
    entity.setDecidedAt(LocalDateTime.now());
    when(decisionMapper.selectOne(any())).thenReturn(entity);

    Optional<PermissionDecisionDto> dto = service.getDecisionByTodoId("todo-2");
    assertThat(dto).isPresent();
    assertThat(dto.get().status()).isEqualTo("DECIDED");
    assertThat(dto.get().source()).isEqualTo("VOIDED");
  }

  @Test
  void updateToolPolicyCreatesNewVersionAndIncrementsVersionNo() {
    AgentDefinitionEntity def = sampleDefinition("def1", "Java 工程师", "ACTIVE", 1);
    def.setVersion(0);
    AgentDefinitionVersionEntity v1 =
        sampleVersion("ver1", "def1", 1, "{\"default\":\"ask\",\"rules\":[]}");
    when(definitionMapper.selectById("def1")).thenReturn(def);
    when(versionMapper.selectOne(any())).thenReturn(v1);
    when(versionMapper.insert(any(AgentDefinitionVersionEntity.class))).thenReturn(1);
    when(definitionMapper.updateById(any(AgentDefinitionEntity.class))).thenReturn(1);

    AgentProfileDto updated =
        service.updateToolPolicy(
            "def1",
            "{\"default\":\"deny\",\"rules\":[{\"tool\":\"edit\",\"decision\":\"allow\"}]}",
            "收紧默认策略",
            0);

    assertThat(updated.currentVersionNo()).isEqualTo(2);
    assertThat(updated.toolPolicyJson()).contains("\"default\":\"deny\"");
    verify(versionMapper).insert(any(AgentDefinitionVersionEntity.class));
  }

  @Test
  void setProfileStatusDisablesAndEnablesDefinition() {
    AgentDefinitionEntity def = sampleDefinition("def1", "Java 工程师", "ACTIVE", 1);
    AgentDefinitionVersionEntity v1 =
        sampleVersion("ver1", "def1", 1, "{\"default\":\"ask\",\"rules\":[]}");
    when(definitionMapper.selectById("def1")).thenReturn(def);
    when(definitionMapper.updateById(any(AgentDefinitionEntity.class))).thenReturn(1);
    when(versionMapper.selectOne(any())).thenReturn(v1);

    AgentProfileDto disabled = service.setProfileStatus("def1", AgentProfileStatus.DISABLED);
    assertThat(disabled.status()).isEqualTo("DISABLED");
  }

  private static AgentDefinitionEntity sampleDefinition(
      String id, String name, String status, int versionNo) {
    AgentDefinitionEntity entity = new AgentDefinitionEntity();
    entity.setId(id);
    entity.setName(name);
    entity.setDescription("desc");
    entity.setProviderCode("OPENCODE_ACP");
    entity.setStatus(status);
    entity.setCurrentVersionNo(versionNo);
    entity.setVersion(0);
    return entity;
  }

  private static AgentDefinitionVersionEntity sampleVersion(
      String id, String defId, int versionNo, String toolPolicyJson) {
    AgentDefinitionVersionEntity entity = new AgentDefinitionVersionEntity();
    entity.setId(id);
    entity.setDefinitionId(defId);
    entity.setVersionNo(versionNo);
    entity.setModel("gateway/claude-sonnet");
    entity.setInstructions("role instructions");
    entity.setToolPolicy(toolPolicyJson);
    entity.setExtraMcpServers("[]");
    entity.setLimits("{\"maxTurnSeconds\":1800}");
    entity.setAutoPostOutput(true);
    return entity;
  }
}
