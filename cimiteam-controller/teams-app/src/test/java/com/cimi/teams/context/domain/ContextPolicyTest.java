package com.cimi.teams.context.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.cimi.teams.platform.core.error.BizException;
import com.cimi.teams.platform.core.error.CommonErrorCode;
import org.junit.jupiter.api.Test;

/** {@link ContextPolicy}、{@link ContextScopeType} 与 {@link ContextItemType} 领域规则单元测试。 */
class ContextPolicyTest {

  @Test
  void parseEnumsIgnoresCaseAndWhitespace() {
    assertThat(ContextScopeType.parse("  conversation ")).isEqualTo(ContextScopeType.CONVERSATION);
    assertThat(ContextScopeType.parse("task")).isEqualTo(ContextScopeType.TASK);
    assertThat(ContextItemType.parse(" decision ")).isEqualTo(ContextItemType.DECISION);
    assertThat(ContextItemType.parse("artifact_ref")).isEqualTo(ContextItemType.ARTIFACT_REF);
  }

  @Test
  void parseEnumsRejectsInvalidValues() {
    assertThatThrownBy(() -> ContextScopeType.parse(" "))
        .isInstanceOf(BizException.class)
        .extracting("errorCode")
        .isEqualTo(CommonErrorCode.COMMON_4000);
    assertThatThrownBy(() -> ContextScopeType.parse("UNKNOWN"))
        .isInstanceOf(BizException.class)
        .extracting("errorCode")
        .isEqualTo(CommonErrorCode.COMMON_4000);
    assertThatThrownBy(() -> ContextItemType.parse("INVALID"))
        .isInstanceOf(BizException.class)
        .extracting("errorCode")
        .isEqualTo(CommonErrorCode.COMMON_4000);
  }

  @Test
  void validateSeqRangeEnforcesPositiveAndMonotonicBounds() {
    ContextPolicy.validateSeqRange(1L, 1L);
    ContextPolicy.validateSeqRange(1L, 50L);

    assertThatThrownBy(() -> ContextPolicy.validateSeqRange(0L, 10L))
        .isInstanceOf(BizException.class)
        .extracting("errorCode")
        .isEqualTo(CommonErrorCode.COMMON_4000);
    assertThatThrownBy(() -> ContextPolicy.validateSeqRange(20L, 10L))
        .isInstanceOf(BizException.class)
        .extracting("errorCode")
        .isEqualTo(CommonErrorCode.COMMON_4000);
  }

  @Test
  void shouldSupersedeReturnsTrueWhenNewRangeCoversExisting() {
    assertThat(ContextPolicy.shouldSupersede(10L, 10L)).isTrue();
    assertThat(ContextPolicy.shouldSupersede(10L, 25L)).isTrue();
    assertThat(ContextPolicy.shouldSupersede(25L, 10L)).isFalse();
  }

  @Test
  void validateTextsRejectsBlankAndOversizedValues() {
    assertThat(ContextPolicy.validateConversationId(" conv-1 ")).isEqualTo("conv-1");
    assertThat(ContextPolicy.validateSummary("  核心结论  ")).isEqualTo("核心结论");
    assertThat(ContextPolicy.validateOptionalText("  ", "模型", 128)).isNull();

    assertThatThrownBy(() -> ContextPolicy.validateTitle(" "))
        .isInstanceOf(BizException.class)
        .extracting("errorCode")
        .isEqualTo(CommonErrorCode.COMMON_4000);
    assertThatThrownBy(() -> ContextPolicy.validateTitle("a".repeat(257)))
        .isInstanceOf(BizException.class)
        .extracting("errorCode")
        .isEqualTo(CommonErrorCode.COMMON_4000);
    assertThatThrownBy(() -> ContextPolicy.validateContent(""))
        .isInstanceOf(BizException.class)
        .extracting("errorCode")
        .isEqualTo(CommonErrorCode.COMMON_4000);
  }
}
