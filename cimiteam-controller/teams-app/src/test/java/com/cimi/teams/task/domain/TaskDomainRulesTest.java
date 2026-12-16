package com.cimi.teams.task.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.cimi.teams.platform.core.error.BizException;
import com.cimi.teams.platform.core.error.CommonErrorCode;
import com.cimi.teams.platform.core.error.TeamsErrorCode;
import org.junit.jupiter.api.Test;

/** {@link TaskDomainRules} 领域规则测试。 */
class TaskDomainRulesTest {

  @Test
  void shouldValidateTitleAndPriorityAndAcceptanceMode() {
    assertThat(TaskDomainRules.requireValidTitle("  重构任务中心  ")).isEqualTo("重构任务中心");
    assertThat(TaskPriority.fromName("HIGH")).isEqualTo(TaskPriority.HIGH);
    assertThat(TaskPriority.fromName(null)).isEqualTo(TaskPriority.MEDIUM);
    assertThat(AcceptanceMode.fromName("MANUAL")).isEqualTo(AcceptanceMode.MANUAL);
    assertThat(AcceptanceMode.fromName(null)).isEqualTo(AcceptanceMode.SELF);

    assertThatThrownBy(() -> TaskDomainRules.requireValidTitle("   "))
        .isInstanceOf(BizException.class)
        .satisfies(
            ex ->
                assertThat(((BizException) ex).getErrorCode())
                    .isEqualTo(CommonErrorCode.COMMON_4000));
  }

  @Test
  void shouldVerifyOptimisticLockVersion() {
    assertThatCode(() -> TaskDomainRules.verifyVersion(3, 3)).doesNotThrowAnyException();
    assertThatCode(() -> TaskDomainRules.verifyVersion(null, 3)).doesNotThrowAnyException();

    assertThatThrownBy(() -> TaskDomainRules.verifyVersion(2, 3))
        .isInstanceOf(BizException.class)
        .satisfies(
            ex -> {
              BizException biz = (BizException) ex;
              assertThat(biz.getErrorCode()).isEqualTo(CommonErrorCode.COMMON_4090);
              assertThat(biz.getDetails()).containsEntry("currentVersion", 3);
            });
  }

  @Test
  void shouldEnforceDeleteAndArchivePreconditions() {
    assertThatCode(() -> TaskDomainRules.requireDeletable("parent-1", TaskStatus.READY, false))
        .doesNotThrowAnyException();

    assertThatThrownBy(() -> TaskDomainRules.requireDeletable(null, TaskStatus.READY, false))
        .isInstanceOf(BizException.class)
        .satisfies(
            ex ->
                assertThat(((BizException) ex).getErrorCode()).isEqualTo(TeamsErrorCode.TASK_4223));

    assertThatThrownBy(
            () -> TaskDomainRules.requireDeletable("parent-1", TaskStatus.IN_PROGRESS, false))
        .isInstanceOf(BizException.class)
        .satisfies(
            ex ->
                assertThat(((BizException) ex).getErrorCode()).isEqualTo(TeamsErrorCode.TASK_4223));

    assertThatThrownBy(() -> TaskDomainRules.requireDeletable("parent-1", TaskStatus.READY, true))
        .isInstanceOf(BizException.class)
        .satisfies(
            ex ->
                assertThat(((BizException) ex).getErrorCode()).isEqualTo(TeamsErrorCode.TASK_4223));

    assertThatCode(() -> TaskDomainRules.requireArchivable(null, TaskStatus.COMPLETED))
        .doesNotThrowAnyException();
    assertThatThrownBy(() -> TaskDomainRules.requireArchivable("parent-1", TaskStatus.COMPLETED))
        .isInstanceOf(BizException.class)
        .satisfies(
            ex ->
                assertThat(((BizException) ex).getErrorCode()).isEqualTo(TeamsErrorCode.TASK_4220));
  }
}
