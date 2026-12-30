package com.cimi.teams.agent.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.cimi.teams.platform.core.error.BizException;
import com.cimi.teams.platform.core.error.CommonErrorCode;
import java.util.List;
import org.junit.jupiter.api.Test;

/** {@link PermissionEvaluatorEngine} 与 {@link AgentDomainRules} 纯领域单元测试。 */
class PermissionEvaluatorEngineTest {

  private final PermissionEvaluatorEngine engine = new PermissionEvaluatorEngine();

  @Test
  void platformDenyOverridesAgentAllowAndSessionAllow() {
    ToolPolicy allowAllPolicy =
        new ToolPolicy(
            PermissionAction.ALLOW,
            List.of(new ToolPolicyRule("bash", "*", PermissionAction.ALLOW)));
    List<SessionPermissionRule> sessionRules =
        List.of(new SessionPermissionRule("bash", "rm -rf", PermissionDecisionValue.ALLOW_ALWAYS));

    PermissionEvaluationResult result =
        engine.evaluate(allowAllPolicy, sessionRules, "bash", "rm -rf /etc");

    assertThat(result.status()).isEqualTo(PermissionDecisionStatus.DECIDED);
    assertThat(result.decision()).isEqualTo(PermissionDecisionValue.REJECT_ONCE);
    assertThat(result.source()).isEqualTo(PermissionDecisionSource.PLATFORM_DENY);
  }

  @Test
  void agentPolicyDenyOverridesSessionAllow() {
    ToolPolicy policy =
        new ToolPolicy(
            PermissionAction.ASK,
            List.of(
                new ToolPolicyRule("bash", "git status*", PermissionAction.ALLOW),
                new ToolPolicyRule("bash", "curl *", PermissionAction.DENY)));
    List<SessionPermissionRule> sessionRules =
        List.of(new SessionPermissionRule("bash", "curl", PermissionDecisionValue.ALLOW_ALWAYS));

    PermissionEvaluationResult result =
        engine.evaluate(policy, sessionRules, "bash", "curl https://example.com");

    assertThat(result.status()).isEqualTo(PermissionDecisionStatus.DECIDED);
    assertThat(result.decision()).isEqualTo(PermissionDecisionValue.REJECT_ONCE);
    assertThat(result.source()).isEqualTo(PermissionDecisionSource.AGENT_POLICY);
  }

  @Test
  void agentPolicyAllowReturnsDecidedAllowOnceWithWildcardAndPrefix() {
    ToolPolicy policy =
        new ToolPolicy(
            PermissionAction.ASK,
            List.of(
                new ToolPolicyRule("edit", null, PermissionAction.ALLOW),
                new ToolPolicyRule("bash", "git status*", PermissionAction.ALLOW),
                new ToolPolicyRule("bash", "./mvnw test", PermissionAction.ALLOW)));

    PermissionEvaluationResult editResult =
        engine.evaluate(policy, List.of(), "edit", "src/Main.java");
    assertThat(editResult.status()).isEqualTo(PermissionDecisionStatus.DECIDED);
    assertThat(editResult.decision()).isEqualTo(PermissionDecisionValue.ALLOW_ONCE);
    assertThat(editResult.source()).isEqualTo(PermissionDecisionSource.AGENT_POLICY);

    PermissionEvaluationResult wildcardResult =
        engine.evaluate(policy, List.of(), "bash", "git status --short");
    assertThat(wildcardResult.status()).isEqualTo(PermissionDecisionStatus.DECIDED);
    assertThat(wildcardResult.decision()).isEqualTo(PermissionDecisionValue.ALLOW_ONCE);
    assertThat(wildcardResult.source()).isEqualTo(PermissionDecisionSource.AGENT_POLICY);

    PermissionEvaluationResult prefixResult =
        engine.evaluate(policy, List.of(), "bash", "./mvnw test -pl teams-app");
    assertThat(prefixResult.status()).isEqualTo(PermissionDecisionStatus.DECIDED);
    assertThat(prefixResult.decision()).isEqualTo(PermissionDecisionValue.ALLOW_ONCE);
    assertThat(prefixResult.source()).isEqualTo(PermissionDecisionSource.AGENT_POLICY);
  }

  @Test
  void agentPolicyTopToBottomFirstMatchWins() {
    ToolPolicy policy =
        new ToolPolicy(
            PermissionAction.DENY,
            List.of(
                new ToolPolicyRule("bash", "git status*", PermissionAction.ALLOW),
                new ToolPolicyRule("bash", "*", PermissionAction.DENY)));

    PermissionEvaluationResult allowed =
        engine.evaluate(policy, List.of(), "bash", "git status -sb");
    assertThat(allowed.decision()).isEqualTo(PermissionDecisionValue.ALLOW_ONCE);
    assertThat(allowed.source()).isEqualTo(PermissionDecisionSource.AGENT_POLICY);

    PermissionEvaluationResult denied =
        engine.evaluate(policy, List.of(), "bash", "git push origin main");
    assertThat(denied.decision()).isEqualTo(PermissionDecisionValue.REJECT_ONCE);
    assertThat(denied.source()).isEqualTo(PermissionDecisionSource.AGENT_POLICY);
  }

  @Test
  void sessionRuleAppliesWhenAgentPolicyAsks() {
    ToolPolicy policy =
        new ToolPolicy(
            PermissionAction.ASK,
            List.of(new ToolPolicyRule("bash", "npm test*", PermissionAction.ASK)));
    List<SessionPermissionRule> sessionRules =
        List.of(
            new SessionPermissionRule("bash", "npm test", PermissionDecisionValue.ALLOW_ALWAYS),
            new SessionPermissionRule("webfetch", null, PermissionDecisionValue.REJECT_ALWAYS));

    PermissionEvaluationResult allowFromSession =
        engine.evaluate(policy, sessionRules, "bash", "npm test --watch=false");
    assertThat(allowFromSession.status()).isEqualTo(PermissionDecisionStatus.DECIDED);
    assertThat(allowFromSession.decision()).isEqualTo(PermissionDecisionValue.ALLOW_ALWAYS);
    assertThat(allowFromSession.source()).isEqualTo(PermissionDecisionSource.SESSION_RULE);

    PermissionEvaluationResult rejectFromSession =
        engine.evaluate(policy, sessionRules, "webfetch", "https://docs.example.com");
    assertThat(rejectFromSession.status()).isEqualTo(PermissionDecisionStatus.DECIDED);
    assertThat(rejectFromSession.decision()).isEqualTo(PermissionDecisionValue.REJECT_ALWAYS);
    assertThat(rejectFromSession.source()).isEqualTo(PermissionDecisionSource.SESSION_RULE);
  }

  @Test
  void returnsPendingWhenNoRuleMatchesAndDefaultIsAsk() {
    ToolPolicy policy = new ToolPolicy(PermissionAction.ASK, List.of());

    PermissionEvaluationResult result = engine.evaluate(policy, List.of(), "bash", "docker ps -a");

    assertThat(result.status()).isEqualTo(PermissionDecisionStatus.PENDING);
    assertThat(result.decision()).isNull();
    assertThat(result.source()).isEqualTo(PermissionDecisionSource.HUMAN);
  }

  @Test
  void defaultPolicyAllowOrDenyWorksWhenNoSpecificRuleMatches() {
    ToolPolicy defaultDeny = new ToolPolicy(PermissionAction.DENY, List.of());
    PermissionEvaluationResult denied =
        engine.evaluate(defaultDeny, List.of(), "webfetch", "https://example.com");
    assertThat(denied.status()).isEqualTo(PermissionDecisionStatus.DECIDED);
    assertThat(denied.decision()).isEqualTo(PermissionDecisionValue.REJECT_ONCE);
    assertThat(denied.source()).isEqualTo(PermissionDecisionSource.AGENT_POLICY);

    ToolPolicy defaultAllow = new ToolPolicy(PermissionAction.ALLOW, List.of());
    PermissionEvaluationResult allowed =
        engine.evaluate(defaultAllow, List.of(), "read", "README.md");
    assertThat(allowed.status()).isEqualTo(PermissionDecisionStatus.DECIDED);
    assertThat(allowed.decision()).isEqualTo(PermissionDecisionValue.ALLOW_ONCE);
    assertThat(allowed.source()).isEqualTo(PermissionDecisionSource.AGENT_POLICY);
  }

  @Test
  void domainRulesValidateFieldsAndEnums() {
    assertThat(AgentProviderType.parse("opencode_acp")).isEqualTo(AgentProviderType.OPENCODE_ACP);
    assertThat(AgentProfileStatus.parse("active")).isEqualTo(AgentProfileStatus.ACTIVE);
    assertThat(PermissionAction.parse("allow")).isEqualTo(PermissionAction.ALLOW);
    assertThat(PermissionDecisionValue.parse("ALLOW_ALWAYS").isAlways()).isTrue();
    assertThat(PermissionDecisionValue.parse("REJECT_ONCE").isAllow()).isFalse();

    assertThat(AgentDomainRules.truncateArgsDigest("a".repeat(2500)))
        .hasSize(AgentDomainRules.ARGS_DIGEST_MAX_LENGTH);

    assertThatThrownBy(() -> AgentDomainRules.validateName("  "))
        .isInstanceOf(BizException.class)
        .extracting(ex -> ((BizException) ex).getErrorCode())
        .isEqualTo(CommonErrorCode.COMMON_4000);

    assertThatThrownBy(() -> AgentDomainRules.verifyExpectedVersion(2, 3))
        .isInstanceOf(BizException.class)
        .extracting(ex -> ((BizException) ex).getErrorCode())
        .isEqualTo(CommonErrorCode.COMMON_4090);
  }
}
