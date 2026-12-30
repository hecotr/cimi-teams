package com.cimi.teams.definition.api;

import com.cimi.teams.platform.core.error.BizException;
import com.cimi.teams.platform.core.error.CommonErrorCode;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

public final class AutonomyPolicy {
  public static final String CREATE = "createTask",
      SPLIT = "createSubtask",
      ASSIGN = "assignTask",
      CLAIM = "claimTask",
      DEPENDENCY = "editDependency";
  private static final Set<String> ACTIONS = Set.of(CREATE, SPLIT, ASSIGN, CLAIM, DEPENDENCY);
  private static final Set<String> ROLES =
      Set.of("ANY_MEMBER", "HUMAN_MEMBER", "AGENT", "OWNER", "ADMIN", "LEADER", "MEMBER");

  private AutonomyPolicy() {}

  public static Map<String, List<String>> merge(
      Map<String, List<String>> base, Map<String, List<String>> changes) {
    Map<String, List<String>> result = new HashMap<>(base);
    // V6 内置策略没有单独的建根任务权限。
    result.putIfAbsent(CREATE, List.of("ANY_MEMBER"));
    if (changes != null) result.putAll(changes);
    if (!ACTIONS.equals(result.keySet()))
      throw new BizException(CommonErrorCode.COMMON_4000, "未知或缺失的自治操作");
    result.replaceAll(
        (action, roles) -> {
          if (roles == null
              || roles.stream().anyMatch(role -> role == null || !ROLES.contains(role))
              || roles.stream().distinct().count() != roles.size())
            throw new BizException(CommonErrorCode.COMMON_4000, "自治角色无效或重复: " + action);
          return List.copyOf(roles);
        });
    return Map.copyOf(result);
  }
}
