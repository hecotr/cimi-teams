package com.cimi.teams.definition.application;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.cimi.teams.definition.api.CollabDefinitionDto;
import com.cimi.teams.definition.api.DefinitionFacade;
import com.cimi.teams.definition.api.GuardPolicyDto;
import com.cimi.teams.definition.api.RoutingPolicyDto;
import com.cimi.teams.definition.domain.BuiltinDefaultDefinition;
import com.cimi.teams.definition.domain.CollabDefinitionStatus;
import com.cimi.teams.definition.domain.CollabMode;
import com.cimi.teams.definition.domain.GuardPolicyConfig;
import com.cimi.teams.definition.domain.RoutingPolicyConfig;
import com.cimi.teams.definition.infrastructure.CollabDefinitionEntity;
import com.cimi.teams.definition.infrastructure.CollabDefinitionMapper;
import com.cimi.teams.definition.infrastructure.CollabDefinitionVersionEntity;
import com.cimi.teams.definition.infrastructure.CollabDefinitionVersionMapper;
import com.cimi.teams.platform.core.error.BizException;
import com.cimi.teams.platform.core.error.CommonErrorCode;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * 协作定义应用服务，实现 {@link DefinitionFacade}（CD-005、CD-008）。
 *
 * <p>一期仅提供内置默认协作定义（Leader 中心化 + 显式 {@code @} + 默认 Guard 参数）的只读查询与新团队默认版本快照绑定；
 * 当团队未自定义或数据库中尚未写入种子数据时，自动安全回退至 {@link BuiltinDefaultDefinition} 领域默认策略。
 */
@Service
public class DefinitionApplicationService implements DefinitionFacade {

  private static final Logger log = LoggerFactory.getLogger(DefinitionApplicationService.class);

  private static final String FIELD_MAX_CHAIN_DEPTH = "maxChainDepth";
  private static final String FIELD_MAX_PING_PONG_TURNS = "maxPingPongTurns";
  private static final String FIELD_PING_PONG_WINDOW_SECONDS = "pingPongWindowSeconds";
  private static final String FIELD_MAX_CONCURRENT_TURNS_PER_TEAM = "maxConcurrentTurnsPerTeam";
  private static final String FIELD_DEBOUNCE_WINDOW_MS = "debounceWindowMs";
  private static final String FIELD_EXPLICIT_MENTION_ENABLED = "explicitMentionEnabled";
  private static final String FIELD_LEADER_DEFAULT_FOR_HUMAN_ENABLED =
      "leaderDefaultForHumanEnabled";
  private static final String FIELD_FAST_ASK_DEGRADED_TO_NORMAL = "fastAskDegradedToNormal";

  private final CollabDefinitionMapper definitionMapper;
  private final CollabDefinitionVersionMapper versionMapper;
  private final ObjectMapper objectMapper;

  /** 团队到已绑定协作定义版本快照的映射（进程内缓存，一期无自定义编辑时用于固定团队绑定的默认版本快照）。 */
  private final ConcurrentMap<String, TeamDefinitionBinding> teamBindings =
      new ConcurrentHashMap<>();

  /**
   * 构造协作定义应用服务。
   *
   * @param definitionMapper 协作定义 Mapper
   * @param versionMapper 协作定义版本 Mapper
   * @param objectMapper JSON 序列化器
   */
  public DefinitionApplicationService(
      CollabDefinitionMapper definitionMapper,
      CollabDefinitionVersionMapper versionMapper,
      ObjectMapper objectMapper) {
    this.definitionMapper = definitionMapper;
    this.versionMapper = versionMapper;
    this.objectMapper = objectMapper;
  }

  /** {@inheritDoc} */
  @Override
  public CollabDefinitionDto getEffectiveDefinitionForTeam(String teamId) {
    String normalizedTeamId = requireNonBlankTeamId(teamId);
    TeamDefinitionBinding binding = teamBindings.get(normalizedTeamId);
    if (binding != null) {
      CollabDefinitionDto resolved =
          loadByDefinitionAndVersionId(binding.definitionId(), binding.versionId());
      if (resolved != null) {
        return resolved;
      }
      return binding.snapshot();
    }
    return getBuiltinDefaultDefinition();
  }

  /** {@inheritDoc} */
  @Override
  public CollabDefinitionDto getBuiltinDefaultDefinition() {
    CollabDefinitionEntity definition =
        definitionMapper.selectOne(
            new LambdaQueryWrapper<CollabDefinitionEntity>()
                .eq(CollabDefinitionEntity::getBuiltin, Boolean.TRUE)
                .eq(CollabDefinitionEntity::getStatus, CollabDefinitionStatus.ACTIVE.name())
                .last("LIMIT 1"));
    if (definition == null) {
      return toDto(BuiltinDefaultDefinition.defaultSpec());
    }
    int targetVersionNo =
        definition.getCurrentVersionNo() != null
            ? definition.getCurrentVersionNo()
            : BuiltinDefaultDefinition.DEFAULT_VERSION_NO;
    CollabDefinitionVersionEntity version =
        versionMapper.selectOne(
            new LambdaQueryWrapper<CollabDefinitionVersionEntity>()
                .eq(CollabDefinitionVersionEntity::getDefinitionId, definition.getId())
                .eq(CollabDefinitionVersionEntity::getVersionNo, targetVersionNo)
                .last("LIMIT 1"));
    if (version == null) {
      return toDto(BuiltinDefaultDefinition.defaultSpec());
    }
    return toDto(definition, version);
  }

  /** {@inheritDoc} */
  @Override
  public GuardPolicyDto getEffectiveGuardPolicy(String teamId) {
    return getEffectiveDefinitionForTeam(teamId).guardPolicy();
  }

  /** {@inheritDoc} */
  @Override
  public CollabDefinitionDto bindDefaultDefinitionToTeam(String teamId) {
    String normalizedTeamId = requireNonBlankTeamId(teamId);
    TeamDefinitionBinding existing = teamBindings.get(normalizedTeamId);
    if (existing != null) {
      return existing.snapshot();
    }
    CollabDefinitionDto defaultDefinition = getBuiltinDefaultDefinition();
    TeamDefinitionBinding created =
        new TeamDefinitionBinding(
            defaultDefinition.definitionId(), defaultDefinition.versionId(), defaultDefinition);
    TeamDefinitionBinding previous = teamBindings.putIfAbsent(normalizedTeamId, created);
    return previous != null ? previous.snapshot() : created.snapshot();
  }

  private CollabDefinitionDto loadByDefinitionAndVersionId(String definitionId, String versionId) {
    CollabDefinitionVersionEntity version = versionMapper.selectById(versionId);
    if (version == null) {
      return null;
    }
    CollabDefinitionEntity definition = definitionMapper.selectById(definitionId);
    if (definition == null) {
      return null;
    }
    return toDto(definition, version);
  }

  private CollabDefinitionDto toDto(
      CollabDefinitionEntity definition, CollabDefinitionVersionEntity version) {
    CollabMode mode = parseModeOrDefault(version.getMode());
    GuardPolicyConfig guardPolicy = parseGuardPolicyOrDefault(version.getGuardPolicy());
    RoutingPolicyConfig routingPolicy = parseRoutingPolicyOrDefault(version.getResponsePolicy());
    int versionNo =
        version.getVersionNo() != null
            ? version.getVersionNo()
            : BuiltinDefaultDefinition.DEFAULT_VERSION_NO;
    String status =
        definition.getStatus() != null
            ? definition.getStatus()
            : CollabDefinitionStatus.ACTIVE.name();
    return new CollabDefinitionDto(
        definition.getId(),
        version.getId(),
        versionNo,
        definition.getName(),
        definition.getDescription(),
        Boolean.TRUE.equals(definition.getBuiltin()),
        status,
        mode.name(),
        version.getInstructions(),
        toGuardPolicyDto(guardPolicy),
        toRoutingPolicyDto(routingPolicy));
  }

  private CollabMode parseModeOrDefault(String modeCode) {
    if (modeCode == null || modeCode.isBlank()) {
      return BuiltinDefaultDefinition.DEFAULT_MODE;
    }
    try {
      return CollabMode.fromCode(modeCode);
    } catch (IllegalArgumentException ex) {
      log.warn("无法识别的协作模式 [{}]，回退内置默认模式", modeCode, ex);
      return BuiltinDefaultDefinition.DEFAULT_MODE;
    }
  }

  private GuardPolicyConfig parseGuardPolicyOrDefault(String guardPolicyJson) {
    GuardPolicyConfig defaults = BuiltinDefaultDefinition.defaultGuardPolicy();
    if (guardPolicyJson == null || guardPolicyJson.isBlank()) {
      return defaults;
    }
    try {
      JsonNode root = objectMapper.readTree(guardPolicyJson);
      int maxChainDepth = readIntOrDefault(root, FIELD_MAX_CHAIN_DEPTH, defaults.maxChainDepth());
      int maxPingPongTurns =
          readIntOrDefault(root, FIELD_MAX_PING_PONG_TURNS, defaults.maxPingPongTurns());
      int pingPongWindowSeconds =
          readIntOrDefault(root, FIELD_PING_PONG_WINDOW_SECONDS, defaults.pingPongWindowSeconds());
      int maxConcurrentTurnsPerTeam =
          readIntOrDefault(
              root, FIELD_MAX_CONCURRENT_TURNS_PER_TEAM, defaults.maxConcurrentTurnsPerTeam());
      long debounceWindowMs =
          readLongOrDefault(root, FIELD_DEBOUNCE_WINDOW_MS, defaults.debounceWindowMs());
      return new GuardPolicyConfig(
          maxChainDepth,
          maxPingPongTurns,
          pingPongWindowSeconds,
          maxConcurrentTurnsPerTeam,
          debounceWindowMs);
    } catch (RuntimeException ex) {
      log.warn("解析 guard_policy JSON 失败或参数越界，回退内置默认 Guard 策略", ex);
      return defaults;
    }
  }

  private RoutingPolicyConfig parseRoutingPolicyOrDefault(String responsePolicyJson) {
    RoutingPolicyConfig defaults = BuiltinDefaultDefinition.defaultRoutingPolicy();
    if (responsePolicyJson == null || responsePolicyJson.isBlank()) {
      return defaults;
    }
    try {
      JsonNode root = objectMapper.readTree(responsePolicyJson);
      boolean explicitMentionEnabled =
          readBooleanOrDefault(
              root, FIELD_EXPLICIT_MENTION_ENABLED, defaults.explicitMentionEnabled());
      boolean leaderDefaultForHumanEnabled =
          readBooleanOrDefault(
              root,
              FIELD_LEADER_DEFAULT_FOR_HUMAN_ENABLED,
              defaults.leaderDefaultForHumanEnabled());
      boolean fastAskDegradedToNormal =
          readBooleanOrDefault(
              root, FIELD_FAST_ASK_DEGRADED_TO_NORMAL, defaults.fastAskDegradedToNormal());
      return new RoutingPolicyConfig(
          explicitMentionEnabled, leaderDefaultForHumanEnabled, fastAskDegradedToNormal);
    } catch (RuntimeException ex) {
      log.warn("解析 response_policy JSON 失败，回退内置默认路由策略", ex);
      return defaults;
    }
  }

  private static int readIntOrDefault(JsonNode root, String fieldName, int defaultValue) {
    JsonNode node = root.get(fieldName);
    return node != null && node.isIntegralNumber() ? node.intValue() : defaultValue;
  }

  private static long readLongOrDefault(JsonNode root, String fieldName, long defaultValue) {
    JsonNode node = root.get(fieldName);
    return node != null && node.isIntegralNumber() ? node.longValue() : defaultValue;
  }

  private static boolean readBooleanOrDefault(
      JsonNode root, String fieldName, boolean defaultValue) {
    JsonNode node = root.get(fieldName);
    return node != null && node.isBoolean() ? node.booleanValue() : defaultValue;
  }

  private static String requireNonBlankTeamId(String teamId) {
    if (teamId == null || teamId.isBlank()) {
      throw new BizException(CommonErrorCode.COMMON_4000, "teamId 不能为空");
    }
    return teamId.trim();
  }

  private static CollabDefinitionDto toDto(BuiltinDefaultDefinition.BuiltinDefinitionSpec spec) {
    return new CollabDefinitionDto(
        spec.definitionId(),
        spec.versionId(),
        spec.versionNo(),
        spec.name(),
        spec.description(),
        spec.builtin(),
        spec.status().name(),
        spec.mode().name(),
        spec.instructions(),
        toGuardPolicyDto(spec.guardPolicy()),
        toRoutingPolicyDto(spec.routingPolicy()));
  }

  private static GuardPolicyDto toGuardPolicyDto(GuardPolicyConfig config) {
    return new GuardPolicyDto(
        config.maxChainDepth(),
        config.maxPingPongTurns(),
        config.pingPongWindowSeconds(),
        config.maxConcurrentTurnsPerTeam(),
        config.debounceWindowMs());
  }

  private static RoutingPolicyDto toRoutingPolicyDto(RoutingPolicyConfig config) {
    return new RoutingPolicyDto(
        config.explicitMentionEnabled(),
        config.leaderDefaultForHumanEnabled(),
        config.fastAskDegradedToNormal());
  }

  private record TeamDefinitionBinding(
      String definitionId, String versionId, CollabDefinitionDto snapshot) {}
}
