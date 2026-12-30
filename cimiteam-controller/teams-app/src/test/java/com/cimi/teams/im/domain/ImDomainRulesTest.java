package com.cimi.teams.im.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.cimi.teams.platform.core.error.BizException;
import com.cimi.teams.platform.core.error.TeamsErrorCode;
import java.time.LocalDateTime;
import org.junit.jupiter.api.Test;

/** {@link ImDomainRules} 领域规则单元测试。 */
class ImDomainRulesTest {

  @Test
  void routineContinuationIsARecognizedMessageOrigin() {
    assertThat(CausationType.parseNullable("ROUTINE")).isEqualTo(CausationType.ROUTINE);
  }

  @Test
  void validateContentRejectsBlankAndOversizedText() {
    assertThatThrownBy(() -> ImDomainRules.validateTextContent("   "))
        .isInstanceOf(BizException.class)
        .extracting(e -> ((BizException) e).getErrorCode())
        .isEqualTo(TeamsErrorCode.IM_4222);

    String oversized = "a".repeat(ImDomainRules.MAX_CONTENT_TEXT_LENGTH + 1);
    assertThatThrownBy(() -> ImDomainRules.validateTextContent(oversized))
        .isInstanceOf(BizException.class)
        .extracting(e -> ((BizException) e).getErrorCode())
        .isEqualTo(TeamsErrorCode.IM_4222);

    ImDomainRules.validateTextContent("hello teams");
  }

  @Test
  void recallWindowAllowsWithinLimitAndAllowsAdminBypass() {
    LocalDateTime sentAt = LocalDateTime.of(2026, 6, 1, 10, 0, 0);
    LocalDateTime withinWindow = sentAt.plusSeconds(119);
    LocalDateTime expired = sentAt.plusSeconds(121);

    ImDomainRules.assertWithinRecallWindow(sentAt, withinWindow, false);
    ImDomainRules.assertWithinRecallWindow(sentAt, expired, true);

    assertThatThrownBy(() -> ImDomainRules.assertWithinRecallWindow(sentAt, expired, false))
        .isInstanceOf(BizException.class)
        .extracting(e -> ((BizException) e).getErrorCode())
        .isEqualTo(TeamsErrorCode.IM_4221);
  }

  @Test
  void syncTruncationTriggersStrictlyAbove500Gap() {
    assertThat(ImDomainRules.shouldTruncateSync(100, 600)).isFalse();
    assertThat(ImDomainRules.shouldTruncateSync(100, 601)).isTrue();
  }

  @Test
  void normalizeLimitClampsBetweenDefaultAndMax() {
    assertThat(ImDomainRules.normalizePageLimit(null)).isEqualTo(50);
    assertThat(ImDomainRules.normalizePageLimit(0)).isEqualTo(50);
    assertThat(ImDomainRules.normalizePageLimit(30)).isEqualTo(30);
    assertThat(ImDomainRules.normalizePageLimit(500)).isEqualTo(200);
  }

  @Test
  void normalizeInteractionModeForTaskThreadRejectsAside() {
    assertThat(
            ImDomainRules.resolveInteractionMode(
                ConversationType.TEAM_CHANNEL, InteractionMode.ASIDE))
        .isEqualTo(InteractionMode.ASIDE);
    assertThat(
            ImDomainRules.resolveInteractionMode(
                ConversationType.TASK_THREAD, InteractionMode.FAST_ASK))
        .isEqualTo(InteractionMode.FAST_ASK);
    assertThatThrownBy(
            () ->
                ImDomainRules.resolveInteractionMode(
                    ConversationType.TASK_THREAD, InteractionMode.ASIDE))
        .isInstanceOf(BizException.class);
  }
}
