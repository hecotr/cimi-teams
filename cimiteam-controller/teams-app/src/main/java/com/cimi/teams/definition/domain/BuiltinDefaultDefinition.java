package com.cimi.teams.definition.domain;

/**
 * 一期内置默认协作定义工厂（CD-005、CD-008）。
 *
 * <p>定义与 Flyway 种子脚本 {@code V6__definition_tables.sql} 完全一致的内置默认定义元数据、防循环 Guard
 * 参数与路由策略，既作为数据库未命中时的安全回退基线，也作为领域层单一事实来源。
 */
public final class BuiltinDefaultDefinition {

  /** 内置默认协作定义主键 ID（与 V6 种子脚本一致）。 */
  public static final String DEFAULT_DEFINITION_ID = "00000000000000000000000000000601";

  /** 内置默认协作定义版本主键 ID（与 V6 种子脚本一致）。 */
  public static final String DEFAULT_VERSION_ID = "00000000000000000000000000000602";

  /** 内置默认协作定义初始版本号。 */
  public static final int DEFAULT_VERSION_NO = 1;

  /** 内置默认协作定义名称。 */
  public static final String DEFAULT_NAME = "默认协作定义（Leader 中心化）";

  /** 内置默认协作定义描述。 */
  public static final String DEFAULT_DESCRIPTION =
      "一期内置默认协作定义：Leader 中心化协作 + 显式 @ 触发 + 防循环 Guard 保护";

  /** 内置默认协作说明。 */
  public static final String DEFAULT_INSTRUCTIONS =
      "默认采用 Leader 中心化协作模式：真人消息未显式 @ 时由 Leader 默认响应，显式 @ 成员必然唤醒，严格遵守防循环与并发限制。";

  /** 一期内置默认协作模式。 */
  public static final CollabMode DEFAULT_MODE = CollabMode.LEADER_CENTRALIZED;

  private static final GuardPolicyConfig DEFAULT_GUARD_POLICY =
      new GuardPolicyConfig(
          GuardPolicyConfig.DEFAULT_MAX_CHAIN_DEPTH,
          GuardPolicyConfig.DEFAULT_MAX_PING_PONG_TURNS,
          GuardPolicyConfig.DEFAULT_PING_PONG_WINDOW_SECONDS,
          GuardPolicyConfig.DEFAULT_MAX_CONCURRENT_TURNS_PER_TEAM,
          GuardPolicyConfig.DEFAULT_DEBOUNCE_WINDOW_MS);

  private static final RoutingPolicyConfig DEFAULT_ROUTING_POLICY =
      RoutingPolicyConfig.defaultPhase1();

  private static final BuiltinDefinitionSpec DEFAULT_SPEC =
      new BuiltinDefinitionSpec(
          DEFAULT_DEFINITION_ID,
          DEFAULT_VERSION_ID,
          DEFAULT_VERSION_NO,
          DEFAULT_NAME,
          DEFAULT_DESCRIPTION,
          true,
          CollabDefinitionStatus.ACTIVE,
          DEFAULT_MODE,
          DEFAULT_INSTRUCTIONS,
          DEFAULT_GUARD_POLICY,
          DEFAULT_ROUTING_POLICY);

  private BuiltinDefaultDefinition() {}

  /**
   * 返回一期内置默认防循环 Guard 策略参数。
   *
   * @return 不可变 Guard 策略配置
   */
  public static GuardPolicyConfig defaultGuardPolicy() {
    return DEFAULT_GUARD_POLICY;
  }

  /**
   * 返回一期内置默认路由策略参数。
   *
   * @return 不可变路由策略配置
   */
  public static RoutingPolicyConfig defaultRoutingPolicy() {
    return DEFAULT_ROUTING_POLICY;
  }

  /**
   * 返回完整的一期内置默认协作定义规格快照。
   *
   * @return 内置默认协作定义规格
   */
  public static BuiltinDefinitionSpec defaultSpec() {
    return DEFAULT_SPEC;
  }

  /**
   * 内置默认协作定义完整不可变规格。
   *
   * @param definitionId 定义 ID
   * @param versionId 版本 ID
   * @param versionNo 版本号
   * @param name 名称
   * @param description 描述
   * @param builtin 是否内置
   * @param status 状态
   * @param mode 协作模式
   * @param instructions 自然语言协作说明
   * @param guardPolicy 防循环 Guard 策略
   * @param routingPolicy 路由与响应策略
   */
  public record BuiltinDefinitionSpec(
      String definitionId,
      String versionId,
      int versionNo,
      String name,
      String description,
      boolean builtin,
      CollabDefinitionStatus status,
      CollabMode mode,
      String instructions,
      GuardPolicyConfig guardPolicy,
      RoutingPolicyConfig routingPolicy) {}
}
