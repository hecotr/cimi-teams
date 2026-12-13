package com.cimi.teams.definition.api;

/**
 * 协作定义模块跨模块对外门面契约（CD-005、CD-008）。
 *
 * <p>供 {@code org}、{@code router}、{@code guard}、{@code session} 等模块只读获取团队生效协作定义、防循环 Guard
 * 参数，以及在新团队创建时绑定默认协作定义版本快照。
 */
public interface DefinitionFacade {
  CollabDefinitionDto versionForTeam(String teamId, String versionId);

  /**
   * 查询指定团队当前生效的协作定义；当团队未自定义或未显式绑定时自动回退至全局内置默认定义。
   *
   * @param teamId 团队 ID
   * @return 团队生效的协作定义 DTO
   */
  CollabDefinitionDto getEffectiveDefinitionForTeam(String teamId);

  /**
   * 查询一期全局内置默认协作定义（Leader 中心化 + 显式 {@code @} + 默认 Guard 参数）。
   *
   * @return 内置默认协作定义 DTO
   */
  CollabDefinitionDto getBuiltinDefaultDefinition();

  /**
   * 查询指定团队当前生效的防循环与频控 Guard 策略参数。
   *
   * @param teamId 团队 ID
   * @return 生效的 Guard 策略 DTO
   */
  GuardPolicyDto getEffectiveGuardPolicy(String teamId);

  /**
   * 为新创建的团队幂等绑定一期内置默认协作定义版本快照。
   *
   * @param teamId 团队 ID
   * @return 绑定后的协作定义版本快照 DTO
   */
  CollabDefinitionDto bindDefaultDefinitionToTeam(String teamId);
}
