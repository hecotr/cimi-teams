package com.cimi.teams.definition.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.cimi.teams.definition.api.CollabDefinitionDto;
import com.cimi.teams.definition.api.GuardPolicyDto;
import com.cimi.teams.definition.domain.BuiltinDefaultDefinition;
import com.cimi.teams.definition.domain.CollabMode;
import com.cimi.teams.definition.infrastructure.CollabDefinitionEntity;
import com.cimi.teams.definition.infrastructure.CollabDefinitionMapper;
import com.cimi.teams.definition.infrastructure.CollabDefinitionVersionEntity;
import com.cimi.teams.definition.infrastructure.CollabDefinitionVersionMapper;
import com.cimi.teams.platform.core.error.BizException;
import com.cimi.teams.platform.core.error.CommonErrorCode;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

/** {@link DefinitionApplicationService} 单元测试，覆盖数据库读取、默认回退、团队绑定与参数校验。 */
class DefinitionApplicationServiceTest {

  private CollabDefinitionMapper definitionMapper;
  private CollabDefinitionVersionMapper versionMapper;
  private ObjectMapper objectMapper;
  private DefinitionApplicationService service;

  @BeforeEach
  void setUp() {
    definitionMapper = mock(CollabDefinitionMapper.class);
    versionMapper = mock(CollabDefinitionVersionMapper.class);
    objectMapper = JsonMapper.builder().build();
    service =
        new DefinitionApplicationService(
            definitionMapper,
            versionMapper,
            objectMapper,
            mock(com.cimi.teams.org.api.OrgFacade.class));
  }

  @Test
  void loadsBuiltinDefaultDefinitionFromDatabaseWhenPresent() {
    CollabDefinitionEntity defEntity = sampleDefEntity();
    CollabDefinitionVersionEntity verEntity = sampleVersionEntity();
    when(definitionMapper.selectOne(any())).thenReturn(defEntity);
    when(versionMapper.selectOne(any())).thenReturn(verEntity);

    CollabDefinitionDto dto = service.getBuiltinDefaultDefinition();

    assertThat(dto.definitionId()).isEqualTo(BuiltinDefaultDefinition.DEFAULT_DEFINITION_ID);
    assertThat(dto.versionId()).isEqualTo(BuiltinDefaultDefinition.DEFAULT_VERSION_ID);
    assertThat(dto.versionNo()).isEqualTo(1);
    assertThat(dto.builtin()).isTrue();
    assertThat(dto.mode()).isEqualTo(CollabMode.LEADER_CENTRALIZED.name());
    assertThat(dto.guardPolicy().maxChainDepth()).isEqualTo(6);
    assertThat(dto.guardPolicy().maxPingPongTurns()).isEqualTo(4);
    assertThat(dto.guardPolicy().pingPongWindowSeconds()).isEqualTo(600);
    assertThat(dto.guardPolicy().maxConcurrentTurnsPerTeam()).isEqualTo(4);
    assertThat(dto.guardPolicy().debounceWindowMs()).isEqualTo(2000L);
    assertThat(dto.routingPolicy().explicitMentionEnabled()).isTrue();
    assertThat(dto.routingPolicy().leaderDefaultForHumanEnabled()).isTrue();
    assertThat(dto.routingPolicy().fastAskDegradedToNormal()).isTrue();
  }

  @Test
  void fallsBackToBuiltinFactoryWhenDatabaseHasNoSeedRecord() {
    when(definitionMapper.selectOne(any())).thenReturn(null);

    CollabDefinitionDto dto = service.getBuiltinDefaultDefinition();

    assertThat(dto.definitionId()).isEqualTo(BuiltinDefaultDefinition.DEFAULT_DEFINITION_ID);
    assertThat(dto.versionId()).isEqualTo(BuiltinDefaultDefinition.DEFAULT_VERSION_ID);
    assertThat(dto.mode()).isEqualTo(CollabMode.LEADER_CENTRALIZED.name());
    assertThat(dto.guardPolicy().maxChainDepth()).isEqualTo(6);
    assertThat(dto.guardPolicy().debounceWindowMs()).isEqualTo(2000L);
  }

  @Test
  void fallsBackToBuiltinPolicyWhenStoredJsonIsMalformed() {
    CollabDefinitionEntity defEntity = sampleDefEntity();
    CollabDefinitionVersionEntity verEntity = sampleVersionEntity();
    verEntity.setGuardPolicy("{invalid-json");
    verEntity.setResponsePolicy("{invalid-json");
    when(definitionMapper.selectOne(any())).thenReturn(defEntity);
    when(versionMapper.selectOne(any())).thenReturn(verEntity);

    CollabDefinitionDto dto = service.getBuiltinDefaultDefinition();

    assertThat(dto.guardPolicy().maxChainDepth()).isEqualTo(6);
    assertThat(dto.guardPolicy().maxPingPongTurns()).isEqualTo(4);
    assertThat(dto.routingPolicy().explicitMentionEnabled()).isTrue();
  }

  @Test
  void returnsDefaultDefinitionForUnboundTeamAndEffectiveGuardPolicy() {
    when(definitionMapper.selectOne(any())).thenReturn(sampleDefEntity());
    when(versionMapper.selectOne(any())).thenReturn(sampleVersionEntity());

    CollabDefinitionDto teamDef = service.getEffectiveDefinitionForTeam("team-100");
    GuardPolicyDto guardPolicy = service.getEffectiveGuardPolicy("team-100");

    assertThat(teamDef.definitionId()).isEqualTo(BuiltinDefaultDefinition.DEFAULT_DEFINITION_ID);
    assertThat(guardPolicy).isEqualTo(teamDef.guardPolicy());
    assertThat(guardPolicy.maxConcurrentTurnsPerTeam()).isEqualTo(4);
  }

  @Test
  void bindsDefaultDefinitionSnapshotToTeamIdempotently() {
    CollabDefinitionEntity defEntity = sampleDefEntity();
    CollabDefinitionVersionEntity verEntity = sampleVersionEntity();
    when(definitionMapper.selectOne(any())).thenReturn(defEntity);
    when(versionMapper.selectOne(any())).thenReturn(verEntity);
    when(versionMapper.selectById(verEntity.getId())).thenReturn(verEntity);
    when(definitionMapper.selectById(defEntity.getId())).thenReturn(defEntity);

    CollabDefinitionDto firstBind = service.bindDefaultDefinitionToTeam("team-new-1");
    CollabDefinitionDto secondBind = service.bindDefaultDefinitionToTeam("team-new-1");
    CollabDefinitionDto effective = service.getEffectiveDefinitionForTeam("team-new-1");

    assertThat(firstBind).isEqualTo(secondBind);
    assertThat(effective.versionId()).isEqualTo(firstBind.versionId());
    assertThat(effective.definitionId()).isEqualTo(firstBind.definitionId());
  }

  @Test
  void rejectsBlankTeamId() {
    assertThatThrownBy(() -> service.getEffectiveDefinitionForTeam(" "))
        .isInstanceOf(BizException.class)
        .extracting(ex -> ((BizException) ex).getErrorCode())
        .isEqualTo(CommonErrorCode.COMMON_4000);

    assertThatThrownBy(() -> service.bindDefaultDefinitionToTeam(null))
        .isInstanceOf(BizException.class)
        .extracting(ex -> ((BizException) ex).getErrorCode())
        .isEqualTo(CommonErrorCode.COMMON_4000);
  }

  private static CollabDefinitionEntity sampleDefEntity() {
    CollabDefinitionEntity entity = new CollabDefinitionEntity();
    entity.setId(BuiltinDefaultDefinition.DEFAULT_DEFINITION_ID);
    entity.setName(BuiltinDefaultDefinition.DEFAULT_NAME);
    entity.setDescription(BuiltinDefaultDefinition.DEFAULT_DESCRIPTION);
    entity.setBuiltin(Boolean.TRUE);
    entity.setCurrentVersionNo(1);
    entity.setStatus("ACTIVE");
    entity.setVersion(0);
    return entity;
  }

  private static CollabDefinitionVersionEntity sampleVersionEntity() {
    CollabDefinitionVersionEntity version = new CollabDefinitionVersionEntity();
    version.setId(BuiltinDefaultDefinition.DEFAULT_VERSION_ID);
    version.setDefinitionId(BuiltinDefaultDefinition.DEFAULT_DEFINITION_ID);
    version.setVersionNo(1);
    version.setMode("LEADER_CENTRALIZED");
    version.setInstructions(BuiltinDefaultDefinition.DEFAULT_INSTRUCTIONS);
    version.setGuardPolicy(
        "{\"maxChainDepth\":6,\"maxPingPongTurns\":4,\"pingPongWindowSeconds\":600,"
            + "\"maxConcurrentTurnsPerTeam\":4,\"debounceWindowMs\":2000}");
    version.setResponsePolicy(
        "{\"explicitMentionEnabled\":true,\"leaderDefaultForHumanEnabled\":true,"
            + "\"fastAskDegradedToNormal\":true}");
    version.setAutonomyPolicy("{\"claimTask\":[\"ANY_MEMBER\"]}");
    return version;
  }
}
