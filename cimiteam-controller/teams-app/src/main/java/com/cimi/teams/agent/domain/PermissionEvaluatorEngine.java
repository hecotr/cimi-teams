package com.cimi.teams.agent.domain;

import java.util.List;
import java.util.regex.Pattern;

/**
 * 纯领域工具权限策略求值引擎（{@code agent-access-opencode-acp.md §5}）。
 *
 * <p>严格遵循以下不可逆优先级链进行策略评估：
 *
 * <ol>
 *   <li><b>平台硬拒绝（{@link PermissionDecisionSource#PLATFORM_DENY}）</b>：命中平台内置或配置的高危黑名单规则，立即返回 {@code
 *       DECIDED(REJECT_ONCE)}，不可被任何 Agent 策略或会话规则覆写；
 *   <li><b>Agent 策略（{@link PermissionDecisionSource#AGENT_POLICY}）</b>：按 {@link ToolPolicy#rules()}
 *       自上而下首条命中求值，未命中时回落 {@link ToolPolicy#defaultAction()}；{@code DENY} 立即拒绝，{@code ALLOW}
 *       立即放行，{@code ASK} 继续进入会话规则求值；
 *   <li><b>会话级记住规则（{@link PermissionDecisionSource#SESSION_RULE}）</b>：检查当前成员会话下未撤销的 {@code
 *       ALLOW_ALWAYS}/{@code REJECT_ALWAYS} 规则；
 *   <li><b>人工审批兜底（{@link PermissionDecisionStatus#PENDING}）</b>：以上均未直接决断时，返回 {@code PENDING}（{@code
 *       source=HUMAN}），交由应用层生成真人待办票据。
 * </ol>
 */
public class PermissionEvaluatorEngine {

  /** 任意工具/任意参数通配符常量。 */
  public static final String WILDCARD_ALL = "*";

  /** 平台默认内置高危命令/操作硬拒绝规则（不可被租户或会话放行）。 */
  private static final List<ToolPolicyRule> DEFAULT_PLATFORM_DENY_RULES =
      List.of(
          new ToolPolicyRule("bash", "rm -rf /*", PermissionAction.DENY),
          new ToolPolicyRule("bash", "rm -rf /", PermissionAction.DENY),
          new ToolPolicyRule("bash", "rm -fr /*", PermissionAction.DENY),
          new ToolPolicyRule("bash", "rm -fr /", PermissionAction.DENY),
          new ToolPolicyRule("bash", "mkfs*", PermissionAction.DENY),
          new ToolPolicyRule("bash", "dd if=*of=/dev/*", PermissionAction.DENY),
          new ToolPolicyRule("bash", ":(){ :|:& };:*", PermissionAction.DENY),
          new ToolPolicyRule("bash", "shutdown*", PermissionAction.DENY),
          new ToolPolicyRule("bash", "reboot*", PermissionAction.DENY));

  private final List<ToolPolicyRule> platformDenyRules;

  /** 使用默认平台硬拒绝规则构造求值引擎。 */
  public PermissionEvaluatorEngine() {
    this(DEFAULT_PLATFORM_DENY_RULES);
  }

  /**
   * 使用自定义平台硬拒绝规则列表构造求值引擎。
   *
   * @param platformDenyRules 平台硬拒绝规则列表
   */
  public PermissionEvaluatorEngine(List<ToolPolicyRule> platformDenyRules) {
    this.platformDenyRules =
        platformDenyRules == null ? DEFAULT_PLATFORM_DENY_RULES : List.copyOf(platformDenyRules);
  }

  /**
   * 按优先级链对一次工具调用请求执行权限求值。
   *
   * @param agentPolicy Agent 当前版本定义的工具权限策略（为空时按默认 {@code ASK} 处理）
   * @param sessionRules 当前成员会话下有效的记住规则列表（可为空）
   * @param toolKind 工具类型（如 {@code bash}、{@code edit}、{@code webfetch}）
   * @param targetText 待匹配目标文本（如命令文本、文件路径、参数摘要或模式提示）
   * @return 权限求值结果
   */
  public PermissionEvaluationResult evaluate(
      ToolPolicy agentPolicy,
      List<SessionPermissionRule> sessionRules,
      String toolKind,
      String targetText) {
    String normalizedTool = toolKind == null ? "" : toolKind.trim();
    String candidate = targetText == null ? "" : targetText.trim();

    // 1. 平台硬拒绝（最高优先级，不可覆盖）
    for (ToolPolicyRule denyRule : platformDenyRules) {
      if (matchesTool(denyRule.tool(), normalizedTool)
          && matchesPattern(denyRule.pattern(), candidate)) {
        return new PermissionEvaluationResult(
            PermissionDecisionStatus.DECIDED,
            PermissionDecisionValue.REJECT_ONCE,
            PermissionDecisionSource.PLATFORM_DENY,
            denyRule.pattern());
      }
    }

    // 2. Agent 工具策略（自上而下首条命中，未命中回落 defaultAction）
    ToolPolicy effectivePolicy = agentPolicy == null ? ToolPolicy.defaultAsk() : agentPolicy;
    PermissionAction resolvedAction = effectivePolicy.defaultAction();
    String matchedAgentPattern = null;
    for (ToolPolicyRule rule : effectivePolicy.rules()) {
      if (matchesTool(rule.tool(), normalizedTool) && matchesPattern(rule.pattern(), candidate)) {
        resolvedAction = rule.decision();
        matchedAgentPattern = rule.pattern();
        break;
      }
    }

    if (resolvedAction == PermissionAction.DENY) {
      return new PermissionEvaluationResult(
          PermissionDecisionStatus.DECIDED,
          PermissionDecisionValue.REJECT_ONCE,
          PermissionDecisionSource.AGENT_POLICY,
          matchedAgentPattern);
    }
    if (resolvedAction == PermissionAction.ALLOW) {
      return new PermissionEvaluationResult(
          PermissionDecisionStatus.DECIDED,
          PermissionDecisionValue.ALLOW_ONCE,
          PermissionDecisionSource.AGENT_POLICY,
          matchedAgentPattern);
    }

    // 3. 会话级记住规则（仅在 Agent 策略为 ASK 时生效）
    if (sessionRules != null) {
      for (SessionPermissionRule sessionRule : sessionRules) {
        if (matchesTool(sessionRule.toolKind(), normalizedTool)
            && matchesPattern(sessionRule.pattern(), candidate)) {
          return new PermissionEvaluationResult(
              PermissionDecisionStatus.DECIDED,
              sessionRule.decision(),
              PermissionDecisionSource.SESSION_RULE,
              sessionRule.pattern());
        }
      }
    }

    // 4. 需人工审批，返回 PENDING 票据
    return new PermissionEvaluationResult(
        PermissionDecisionStatus.PENDING, null, PermissionDecisionSource.HUMAN, null);
  }

  /**
   * 判断规则工具标识是否匹配目标工具类型。
   *
   * @param ruleTool 规则中的工具标识（{@code *} 匹配全部）
   * @param actualTool 实际工具类型
   * @return 匹配返回 {@code true}
   */
  public static boolean matchesTool(String ruleTool, String actualTool) {
    if (ruleTool == null || ruleTool.isBlank() || WILDCARD_ALL.equals(ruleTool.trim())) {
      return true;
    }
    return ruleTool.trim().equalsIgnoreCase(actualTool == null ? "" : actualTool.trim());
  }

  /**
   * 判断规则模式是否匹配候选文本。
   *
   * <p>规则为空或 {@code *} 时匹配全部；含 {@code *} 时按通配符匹配；不含 {@code *} 时按前缀匹配（对齐 {@code phase1-db-schema.md
   * §5.4}）。
   *
   * @param pattern 规则模式
   * @param candidate 待匹配文本
   * @return 匹配返回 {@code true}
   */
  public static boolean matchesPattern(String pattern, String candidate) {
    if (pattern == null || pattern.isBlank() || WILDCARD_ALL.equals(pattern.trim())) {
      return true;
    }
    if (candidate == null || candidate.isBlank()) {
      return false;
    }
    String trimmedPattern = pattern.trim();
    String trimmedCandidate = candidate.trim();
    if (!trimmedPattern.contains(WILDCARD_ALL)) {
      return trimmedCandidate.startsWith(trimmedPattern);
    }
    String regex = wildcardToRegex(trimmedPattern);
    return Pattern.compile(regex, Pattern.DOTALL).matcher(trimmedCandidate).matches();
  }

  private static String wildcardToRegex(String wildcard) {
    StringBuilder sb = new StringBuilder(wildcard.length() + 16);
    sb.append('^');
    String[] parts = wildcard.split("\\*", -1);
    for (int i = 0; i < parts.length; i++) {
      if (i > 0) {
        sb.append(".*");
      }
      if (!parts[i].isEmpty()) {
        sb.append(Pattern.quote(parts[i]));
      }
    }
    sb.append('$');
    return sb.toString();
  }
}
