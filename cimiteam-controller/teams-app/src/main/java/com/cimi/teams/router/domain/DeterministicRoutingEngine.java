package com.cimi.teams.router.domain;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * 纯领域确定性规则路由引擎（AG-001 / R10 / R26 / R28）。
 *
 * <p>严格按以下确定性优先级求值：
 *
 * <ol>
 *   <li>Stage 0：{@code ASSISTANT} 发送者或 {@code FAST_PATH} 触发源固定走 {@code NONE}（R28）。
 *   <li>Stage 0：{@code SYSTEM} 消息不触发 Agent 唤醒。
 *   <li>Stage 0：{@code ASIDE} 旁白模式跳过唤醒。
 *   <li>Stage 0：{@code agentReadable = false} 跳过唤醒（R10）。
 *   <li>Stage 1：{@code FAST_ASK} 若一期降级开关开启则按 {@code NORMAL} 规则匹配并标注 {@code FAST_ASK_DEGRADED}（R28）。
 *   <li>Stage 2：结构化显式 {@code @} 提及（{@code MEMBER} / {@code LEADER}，屏蔽 {@code ALL_HUMANS} 与自触发）。
 *   <li>Stage 3：无显式 {@code @} 时，仅 {@code senderType = HUMAN} 允许命中 {@code LEADER_DEFAULT}（R26）。
 *   <li>Stage 4：兜底返回 {@code NO_TARGET}。
 * </ol>
 */
public final class DeterministicRoutingEngine {

  /** 路由决策查询默认条数。 */
  public static final int DEFAULT_LIMIT = 50;

  /** 路由决策查询最大条数。 */
  public static final int MAX_LIMIT = 200;

  private static final String SENDER_HUMAN = "HUMAN";
  private static final String SENDER_SYSTEM = "SYSTEM";
  private static final String SENDER_ASSISTANT = "ASSISTANT";
  private static final String MODE_ASIDE = "ASIDE";
  private static final String MODE_FAST_ASK = "FAST_ASK";
  private static final String CAUSATION_FAST_PATH = "FAST_PATH";
  private static final String MENTION_MEMBER = "MEMBER";
  private static final String MENTION_LEADER = "LEADER";
  private static final String MENTION_ALL_HUMANS = "ALL_HUMANS";

  private DeterministicRoutingEngine() {}

  /**
   * 根据输入上下文执行确定性路由决策。
   *
   * @param context 路由输入上下文（非空）
   * @return 路由决策结果
   */
  public static RouteDecision decide(RoutingContext context) {
    return decide(context, null);
  }

  private static final java.util.regex.Pattern GREETING =
      java.util.regex.Pattern.compile("(?:大家好|早上好|晚上好|谢谢大家|辛苦了|晚安)[！!。]*");

  public static RouteDecision decide(RoutingContext context, String text) {
    return decide(context, text, false);
  }

  private static final java.util.regex.Pattern PROGRESS =
      java.util.regex.Pattern.compile(
          "(?:请问[，, ]*)?(?:当前|现在)?(?:这个|本)?(?:任务)?(?:进度(?:如何|怎么样|到哪了|是多少)?|做到哪了|什么进度|进展如何|进展怎么样|任务状态)[?？。]*");

  private static RouteRuleCode question(String raw) {
    String text = raw.strip().replaceFirst("[?？。]+$", "");
    if (PROGRESS.matcher(text).matches()) return RouteRuleCode.FAST_PROGRESS;
    return switch (text) {
      case "成员状态", "成员状态如何", "执行人状态", "谁在负责", "谁在执行", "当前成员状态" -> RouteRuleCode.FAST_MEMBERS;
      case "产物在哪", "产物在哪里", "任务产物在哪", "产物位置", "查看产物", "交付物在哪里" -> RouteRuleCode.FAST_ARTIFACTS;
      case "简短总结", "总结一下", "任务总结", "总结一下当前任务", "总结一下任务", "任务概况" -> RouteRuleCode.FAST_SUMMARY;
      default -> null;
    };
  }

  public static RouteDecision decide(RoutingContext context, String text, boolean taskThread) {
    Objects.requireNonNull(context, "context must not be null");

    // Stage 0.1: R28 — ASSISTANT 发送者或 FAST_PATH 来源固定走 NONE
    if (SENDER_ASSISTANT.equalsIgnoreCase(context.senderType())
        || CAUSATION_FAST_PATH.equalsIgnoreCase(context.causationType())) {
      return RouteDecision.none(
          RouteRuleCode.ASSISTANT_OR_FAST_PATH_SKIP, "ASSISTANT 发送者或 FAST_PATH 来源消息固定不唤醒 Agent");
    }

    // Stage 0.2: 系统消息不唤醒 Agent
    if (SENDER_SYSTEM.equalsIgnoreCase(context.senderType())) {
      return RouteDecision.none(RouteRuleCode.NO_TARGET, "系统消息不触发 Agent 路由唤醒");
    }

    // Stage 0.3: ASIDE 旁白模式禁唤 Agent
    if (MODE_ASIDE.equalsIgnoreCase(context.interactionMode())) {
      return RouteDecision.none(RouteRuleCode.ASIDE_SKIP, "旁白模式（ASIDE）消息不唤醒 Agent");
    }

    // Stage 0.4: R10 — Agent 不可读消息跳过路由
    if (!context.agentReadable()) {
      return RouteDecision.none(RouteRuleCode.AGENT_UNREADABLE_SKIP, "消息对 Agent 不可读，跳过唤醒");
    }

    if (taskThread
        && text != null
        && context.mentions().isEmpty()
        && SENDER_HUMAN.equalsIgnoreCase(context.senderType())
        && ("NORMAL".equalsIgnoreCase(context.interactionMode())
            || MODE_FAST_ASK.equalsIgnoreCase(context.interactionMode()))
        && text.length() <= 64) {
      var rule = question(text);
      if (rule != null)
        return new RouteDecision(RouteAction.NONE, RoutePath.FAST, rule, List.of(), "只读查询当前任务");
    }

    // Stage 1: R28 — FAST_ASK 一期降级判定
    boolean isFastAsk = MODE_FAST_ASK.equalsIgnoreCase(context.interactionMode());
    if (isFastAsk && !context.fastAskDegradedToNormal()) {
      return RouteDecision.none(
          RouteRuleCode.ASSISTANT_OR_FAST_PATH_SKIP, "FAST_ASK 未开启一期降级，跳过慢路径唤醒");
    }

    // Stage 2: 显式结构化 @ 匹配
    if (!context.mentions().isEmpty()) {
      if (!context.explicitMentionEnabled()) {
        return RouteDecision.none(RouteRuleCode.NO_TARGET, "当前协作策略未开启显式 @ 唤醒");
      }
      List<String> targets = resolveMentionTargets(context);
      if (!targets.isEmpty()) {
        RouteRuleCode ruleCode =
            isFastAsk ? RouteRuleCode.FAST_ASK_DEGRADED : RouteRuleCode.EXPLICIT_MENTION;
        String reason =
            isFastAsk ? "一期 FAST_ASK 降级为 NORMAL，命中显式 @ 提及唤醒目标 Agent" : "命中结构化显式 @ 提及，唤醒目标 Agent";
        return RouteDecision.wakeSlow(ruleCode, targets, reason);
      }
      return RouteDecision.none(RouteRuleCode.NO_TARGET, "显式 @ 提及未命中任何活跃且非发送者自身的 Agent 成员");
    }

    // Stage 3: R26 — LEADER_DEFAULT 仅限 senderType = HUMAN
    if (context.leaderDefaultForHumanEnabled()
        && SENDER_HUMAN.equalsIgnoreCase(context.senderType())
        && isValidWakeTarget(
            context.activeAgentLeaderMemberId(),
            context.activeAgentMemberIds(),
            context.senderMemberId())) {
      if ("NORMAL".equalsIgnoreCase(context.interactionMode())
          && text != null
          && GREETING.matcher(text.strip()).matches()) {
        return RouteDecision.none(RouteRuleCode.SMALL_TALK_SKIP, "普通寒暄不唤醒默认 Leader");
      }
      RouteRuleCode ruleCode =
          isFastAsk ? RouteRuleCode.FAST_ASK_DEGRADED : RouteRuleCode.LEADER_DEFAULT;
      String reason =
          isFastAsk
              ? "一期 FAST_ASK 降级为 NORMAL，真人消息无显式 @ 触发 Leader 默认响应"
              : "真人消息无显式 @ 提及，触发团队活跃 Agent Leader 默认响应";
      return RouteDecision.wakeSlow(ruleCode, List.of(context.activeAgentLeaderMemberId()), reason);
    }

    // Stage 4: 兜底无目标
    return RouteDecision.none(RouteRuleCode.NO_TARGET, "未命中任何可唤醒的 Agent 路由规则");
  }

  /**
   * 规范化路由决策查询条数上限。
   *
   * @param limit 请求条数
   * @return 落在 {@code [1, 200]} 内的有效条数（非正数时取默认 50）
   */
  public static int clampLimit(int limit) {
    if (limit <= 0) {
      return DEFAULT_LIMIT;
    }
    return Math.min(limit, MAX_LIMIT);
  }

  private static List<String> resolveMentionTargets(RoutingContext context) {
    Set<String> targets = new LinkedHashSet<>();
    for (RoutingMention mention : context.mentions()) {
      if (mention == null || mention.targetType() == null) {
        continue;
      }
      if (MENTION_ALL_HUMANS.equalsIgnoreCase(mention.targetType())) {
        // IM-021: @ALL_HUMANS 永远不唤醒 Agent
        continue;
      }
      if (MENTION_MEMBER.equalsIgnoreCase(mention.targetType())) {
        if (isValidWakeTarget(
            mention.targetMemberId(), context.activeAgentMemberIds(), context.senderMemberId())) {
          targets.add(mention.targetMemberId());
        }
      } else if (MENTION_LEADER.equalsIgnoreCase(mention.targetType())) {
        String candidate =
            (mention.targetMemberId() != null && !mention.targetMemberId().isBlank())
                ? mention.targetMemberId()
                : context.activeAgentLeaderMemberId();
        if (isValidWakeTarget(
            candidate, context.activeAgentMemberIds(), context.senderMemberId())) {
          targets.add(candidate);
        }
      }
    }
    return List.copyOf(targets);
  }

  private static boolean isValidWakeTarget(
      String candidateMemberId, Set<String> activeAgentMemberIds, String senderMemberId) {
    if (candidateMemberId == null || candidateMemberId.isBlank()) {
      return false;
    }
    if (candidateMemberId.equals(senderMemberId)) {
      return false;
    }
    return activeAgentMemberIds.contains(candidateMemberId);
  }
}
