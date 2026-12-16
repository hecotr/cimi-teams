package com.cimi.teams.workspace.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.cimi.teams.platform.core.error.BizException;
import com.cimi.teams.platform.core.error.CommonErrorCode;
import org.junit.jupiter.api.Test;

/** {@link ArtifactVersionStatus} 状态机流转（R30: {@code PUBLISHED → ACCEPTED / REJECTED}）单元测试。 */
class ArtifactVersionStatusTest {

  @Test
  void publishedTransitionsToAcceptedAndRejected() {
    assertThat(ArtifactVersionStatus.PUBLISHED.transition(ArtifactVersionCommand.ACCEPT))
        .isEqualTo(ArtifactVersionStatus.ACCEPTED);
    assertThat(ArtifactVersionStatus.PUBLISHED.transition(ArtifactVersionCommand.REJECT))
        .isEqualTo(ArtifactVersionStatus.REJECTED);
  }

  @Test
  void terminalStatusesRejectFurtherTransitions() {
    assertThatThrownBy(
            () -> ArtifactVersionStatus.ACCEPTED.transition(ArtifactVersionCommand.REJECT))
        .isInstanceOf(BizException.class)
        .satisfies(
            ex ->
                assertThat(((BizException) ex).getErrorCode())
                    .isEqualTo(CommonErrorCode.COMMON_4221));

    assertThatThrownBy(
            () -> ArtifactVersionStatus.REJECTED.transition(ArtifactVersionCommand.ACCEPT))
        .isInstanceOf(BizException.class)
        .satisfies(
            ex ->
                assertThat(((BizException) ex).getErrorCode())
                    .isEqualTo(CommonErrorCode.COMMON_4221));

    assertThat(ArtifactVersionStatus.ACCEPTED.canTransition(ArtifactVersionCommand.ACCEPT))
        .isFalse();
    assertThat(ArtifactVersionStatus.REJECTED.canTransition(ArtifactVersionCommand.REJECT))
        .isFalse();
  }

  @Test
  void fromCodeParsesValidValuesAndRejectsUnknown() {
    assertThat(ArtifactVersionStatus.fromCode("published"))
        .isEqualTo(ArtifactVersionStatus.PUBLISHED);
    assertThat(ArtifactVersionStatus.fromCode("ACCEPTED"))
        .isEqualTo(ArtifactVersionStatus.ACCEPTED);

    assertThatThrownBy(() -> ArtifactVersionStatus.fromCode("DRAFT"))
        .isInstanceOf(BizException.class)
        .satisfies(
            ex ->
                assertThat(((BizException) ex).getErrorCode())
                    .isEqualTo(CommonErrorCode.COMMON_4000));
  }
}
