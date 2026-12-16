package com.cimi.teams.router.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** {@link DeterministicRoutingEngine} 纯领域确定性路由引擎单元测试（AG-001 / R26 / R28）。 */
class DeterministicRoutingEngineTest {

  @Test
  void assistantSenderAndFastPathCausationAlwaysRouteToNoneR28() {
    RoutingContext assistantCtx =
        new RoutingContext(
            "ASSISTANT",
            "assistant-1",
            "NORMAL",
            null,
            true,
            List.of(new RoutingMention("MEMBER", "agent-1")),
            Set.of("agent-1"),
            "agent-1",
            true,
            true,
            true);

    RouteDecision assistantDecision = DeterministicRoutingEngine.decide(assistantCtx);
    assertThat(assistantDecision.action()).isEqualTo(RouteAction.NONE);
    assertThat(assistantDecision.path()).isEqualTo(RoutePath.NONE);
    assertThat(assistantDecision.ruleCode()).isEqualTo(RouteRuleCode.ASSISTANT_OR_FAST_PATH_SKIP);
    assertThat(assistantDecision.targetMemberIds()).isEmpty();

    RoutingContext fastPathCtx =
        new RoutingContext(
            "HUMAN",
            "human-1",
            "NORMAL",
            "FAST_PATH",
            true,
            List.of(new RoutingMention("MEMBER", "agent-1")),
            Set.of("agent-1"),
            "agent-1",
            true,
            true,
            true);

    RouteDecision fastPathDecision = DeterministicRoutingEngine.decide(fastPathCtx);
    assertThat(fastPathDecision.action()).isEqualTo(RouteAction.NONE);
    assertThat(fastPathDecision.ruleCode()).isEqualTo(RouteRuleCode.ASSISTANT_OR_FAST_PATH_SKIP);
  }

  @Test
  void asideModeAndUnreadableMessagesAreSkipped() {
    RoutingContext asideCtx =
        new RoutingContext(
            "HUMAN",
            "human-1",
            "ASIDE",
            null,
            true,
            List.of(new RoutingMention("MEMBER", "agent-1")),
            Set.of("agent-1"),
            "agent-1",
            true,
            true,
            true);
    RouteDecision asideDecision = DeterministicRoutingEngine.decide(asideCtx);
    assertThat(asideDecision.action()).isEqualTo(RouteAction.NONE);
    assertThat(asideDecision.ruleCode()).isEqualTo(RouteRuleCode.ASIDE_SKIP);

    RoutingContext unreadableCtx =
        new RoutingContext(
            "HUMAN",
            "human-1",
            "NORMAL",
            null,
            false,
            List.of(new RoutingMention("MEMBER", "agent-1")),
            Set.of("agent-1"),
            "agent-1",
            true,
            true,
            true);
    RouteDecision unreadableDecision = DeterministicRoutingEngine.decide(unreadableCtx);
    assertThat(unreadableDecision.action()).isEqualTo(RouteAction.NONE);
    assertThat(unreadableDecision.ruleCode()).isEqualTo(RouteRuleCode.AGENT_UNREADABLE_SKIP);
  }

  @Test
  void explicitMentionWakesActiveAgentsExcludesSelfAndAllHumans() {
    RoutingContext ctx =
        new RoutingContext(
            "AGENT",
            "agent-1",
            "NORMAL",
            "ACTIVATION",
            true,
            List.of(
                new RoutingMention("MEMBER", "agent-1"),
                new RoutingMention("MEMBER", "agent-2"),
                new RoutingMention("ALL_HUMANS", null),
                new RoutingMention("LEADER", null)),
            Set.of("agent-1", "agent-2", "agent-leader"),
            "agent-leader",
            true,
            true,
            true);

    RouteDecision decision = DeterministicRoutingEngine.decide(ctx);

    assertThat(decision.action()).isEqualTo(RouteAction.WAKE_AGENTS);
    assertThat(decision.path()).isEqualTo(RoutePath.SLOW);
    assertThat(decision.ruleCode()).isEqualTo(RouteRuleCode.EXPLICIT_MENTION);
    assertThat(decision.targetMemberIds()).containsExactly("agent-2", "agent-leader");
  }

  @Test
  void leaderDefaultOnlyMatchesHumanSenderR26() {
    RoutingContext humanCtx =
        new RoutingContext(
            "HUMAN",
            "human-1",
            "NORMAL",
            null,
            true,
            List.of(),
            Set.of("agent-leader", "agent-2"),
            "agent-leader",
            true,
            true,
            true);
    RouteDecision humanDecision = DeterministicRoutingEngine.decide(humanCtx);
    assertThat(humanDecision.action()).isEqualTo(RouteAction.WAKE_AGENTS);
    assertThat(humanDecision.path()).isEqualTo(RoutePath.SLOW);
    assertThat(humanDecision.ruleCode()).isEqualTo(RouteRuleCode.LEADER_DEFAULT);
    assertThat(humanDecision.targetMemberIds()).containsExactly("agent-leader");

    // R26: Agent 发出的无 @ 消息绝不触发 LEADER_DEFAULT
    RoutingContext agentCtx =
        new RoutingContext(
            "AGENT",
            "agent-2",
            "NORMAL",
            "ACTIVATION",
            true,
            List.of(),
            Set.of("agent-leader", "agent-2"),
            "agent-leader",
            true,
            true,
            true);
    RouteDecision agentDecision = DeterministicRoutingEngine.decide(agentCtx);
    assertThat(agentDecision.action()).isEqualTo(RouteAction.NONE);
    assertThat(agentDecision.path()).isEqualTo(RoutePath.NONE);
    assertThat(agentDecision.ruleCode()).isEqualTo(RouteRuleCode.NO_TARGET);
    assertThat(agentDecision.targetMemberIds()).isEmpty();
  }

  @Test
  void fastAskDegradesToNormalWithFastAskDegradedRuleCodeR28() {
    RoutingContext fastAskCtx =
        new RoutingContext(
            "HUMAN",
            "human-1",
            "FAST_ASK",
            null,
            true,
            List.of(),
            Set.of("agent-leader"),
            "agent-leader",
            true,
            true,
            true);

    RouteDecision decision = DeterministicRoutingEngine.decide(fastAskCtx);

    assertThat(decision.action()).isEqualTo(RouteAction.WAKE_AGENTS);
    assertThat(decision.path()).isEqualTo(RoutePath.SLOW);
    assertThat(decision.ruleCode()).isEqualTo(RouteRuleCode.FAST_ASK_DEGRADED);
    assertThat(decision.targetMemberIds()).containsExactly("agent-leader");
  }

  @Test
  void explicitMentionOfHumanOnlyDoesNotFallBackToLeaderDefault() {
    RoutingContext ctx =
        new RoutingContext(
            "HUMAN",
            "human-1",
            "NORMAL",
            null,
            true,
            List.of(new RoutingMention("MEMBER", "human-2")),
            Set.of("agent-leader"),
            "agent-leader",
            true,
            true,
            true);

    RouteDecision decision = DeterministicRoutingEngine.decide(ctx);

    assertThat(decision.action()).isEqualTo(RouteAction.NONE);
    assertThat(decision.ruleCode()).isEqualTo(RouteRuleCode.NO_TARGET);
  }

  @Test
  void progressRequiresAReadableHumanTaskQuestionWithoutAnExplicitTarget() {
    var normal =
        new RoutingContext(
            "HUMAN",
            "human",
            "NORMAL",
            null,
            true,
            List.of(),
            Set.of("leader"),
            "leader",
            true,
            true,
            true);
    var mention =
        new RoutingContext(
            "HUMAN",
            "human",
            "NORMAL",
            null,
            true,
            List.of(new RoutingMention("MEMBER", "leader")),
            Set.of("leader"),
            "leader",
            true,
            true,
            true);
    var unreadable =
        new RoutingContext(
            "HUMAN",
            "human",
            "NORMAL",
            null,
            false,
            List.of(),
            Set.of("leader"),
            "leader",
            true,
            true,
            true);
    var agent =
        new RoutingContext(
            "AGENT",
            "agent",
            "NORMAL",
            null,
            true,
            List.of(),
            Set.of("leader"),
            "leader",
            true,
            true,
            true);
    String question = "任务进度如何？";
    assertThat(DeterministicRoutingEngine.decide(normal, question, true).path())
        .isEqualTo(RoutePath.FAST);
    assertThat(DeterministicRoutingEngine.decide(normal, question, false).ruleCode())
        .isEqualTo(RouteRuleCode.LEADER_DEFAULT);
    assertThat(DeterministicRoutingEngine.decide(normal, question + "请继续执行", true).path())
        .isEqualTo(RoutePath.SLOW);
    assertThat(DeterministicRoutingEngine.decide(mention, question, true).ruleCode())
        .isEqualTo(RouteRuleCode.EXPLICIT_MENTION);
    assertThat(DeterministicRoutingEngine.decide(unreadable, question, true).ruleCode())
        .isEqualTo(RouteRuleCode.AGENT_UNREADABLE_SKIP);
    assertThat(DeterministicRoutingEngine.decide(agent, question, true).path())
        .isEqualTo(RoutePath.NONE);
  }
}
