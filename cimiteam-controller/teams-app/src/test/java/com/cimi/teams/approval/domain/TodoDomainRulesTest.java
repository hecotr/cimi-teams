package com.cimi.teams.approval.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.cimi.teams.platform.core.error.BizException;
import com.cimi.teams.platform.core.error.CommonErrorCode;
import com.cimi.teams.platform.core.error.TeamsErrorCode;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.Test;

/** {@link TodoDomainRules} 与待办领域枚举单元测试（TDD）。 */
class TodoDomainRulesTest {

  @Test
  void parseHumanTodoTypeSupportsCanonicalNamesAndApiAliases() {
    assertThat(HumanTodoType.parse("PERMISSION_APPROVAL"))
        .isEqualTo(HumanTodoType.PERMISSION_APPROVAL);
    assertThat(HumanTodoType.parse("TOOL_PERMISSION")).isEqualTo(HumanTodoType.PERMISSION_APPROVAL);
    assertThat(HumanTodoType.parse("TASK_ACCEPTANCE")).isEqualTo(HumanTodoType.TASK_ACCEPTANCE);
    assertThat(HumanTodoType.parse("ACCEPTANCE")).isEqualTo(HumanTodoType.TASK_ACCEPTANCE);
    assertThat(HumanTodoType.parse("GUARD_CONTINUE")).isEqualTo(HumanTodoType.GUARD_CONTINUE);
    assertThat(HumanTodoType.parse("GUARD_CONFIRM")).isEqualTo(HumanTodoType.GUARD_CONTINUE);
    assertThat(HumanTodoType.parse("CLARIFICATION")).isEqualTo(HumanTodoType.CLARIFICATION);
    assertThat(HumanTodoType.parse("QUESTION")).isEqualTo(HumanTodoType.CLARIFICATION);
    assertThat(HumanTodoType.parse("GENERAL_APPROVAL")).isEqualTo(HumanTodoType.GENERAL_APPROVAL);
    assertThat(HumanTodoType.parse("APPROVAL")).isEqualTo(HumanTodoType.GENERAL_APPROVAL);

    assertThatThrownBy(() -> HumanTodoType.parse("UNKNOWN"))
        .isInstanceOf(BizException.class)
        .extracting("errorCode")
        .isEqualTo(CommonErrorCode.COMMON_4000);
  }

  @Test
  void validateCanDecideRejectsVoidedExpiredWith4221AndDecidedWith4091() {
    assertThatCode(() -> TodoDomainRules.validateCanDecide(HumanTodoStatus.OPEN, null, null))
        .doesNotThrowAnyException();

    assertThatThrownBy(
            () ->
                TodoDomainRules.validateCanDecide(
                    HumanTodoStatus.VOIDED, null, TodoDomainRules.VOID_REASON_ACTIVATION_ENDED))
        .isInstanceOf(BizException.class)
        .satisfies(
            ex -> {
              BizException biz = (BizException) ex;
              assertThat(biz.getErrorCode()).isEqualTo(TeamsErrorCode.TODO_4221);
              assertThat(biz.getDetails())
                  .containsEntry("voidReason", TodoDomainRules.VOID_REASON_ACTIVATION_ENDED);
            });

    assertThatThrownBy(() -> TodoDomainRules.validateCanDecide(HumanTodoStatus.EXPIRED, null, null))
        .isInstanceOf(BizException.class)
        .extracting("errorCode")
        .isEqualTo(TeamsErrorCode.TODO_4221);

    assertThatThrownBy(
            () -> TodoDomainRules.validateCanDecide(HumanTodoStatus.DECIDED, "APPROVE", null))
        .isInstanceOf(BizException.class)
        .satisfies(
            ex -> {
              BizException biz = (BizException) ex;
              assertThat(biz.getErrorCode()).isEqualTo(TeamsErrorCode.TODO_4091);
              assertThat(biz.getDetails()).containsEntry("decision", "APPROVE");
            });
  }

  @Test
  void validateDecisionForTypeEnforcesTypeMappingAndRejectComment() {
    assertThatCode(
            () ->
                TodoDomainRules.validateDecisionForType(
                    HumanTodoType.PERMISSION_APPROVAL, TodoDecisionValue.ALLOW_ONCE, null))
        .doesNotThrowAnyException();

    assertThatCode(
            () ->
                TodoDomainRules.validateDecisionForType(
                    HumanTodoType.TASK_ACCEPTANCE, TodoDecisionValue.REJECT, "分页参数不合规"))
        .doesNotThrowAnyException();

    assertThatThrownBy(
            () ->
                TodoDomainRules.validateDecisionForType(
                    HumanTodoType.PERMISSION_APPROVAL, TodoDecisionValue.APPROVE, null))
        .isInstanceOf(BizException.class)
        .extracting("errorCode")
        .isEqualTo(TeamsErrorCode.TODO_4222);

    assertThatThrownBy(
            () ->
                TodoDomainRules.validateDecisionForType(
                    HumanTodoType.TASK_ACCEPTANCE, TodoDecisionValue.REJECT, "  "))
        .isInstanceOf(BizException.class)
        .extracting("errorCode")
        .isEqualTo(CommonErrorCode.COMMON_4000);
  }

  @Test
  void computeInputHashIsOrderIndependentAndRejectsEmptyVersions() {
    String hashA = TodoDomainRules.computeInputHash(List.of("v2", "v1"));
    String hashB = TodoDomainRules.computeInputHash(List.of("v1", "v2"));
    assertThat(hashA).isEqualTo(hashB).hasSize(64);

    assertThatThrownBy(() -> TodoDomainRules.computeInputHash(List.of()))
        .isInstanceOf(BizException.class)
        .extracting("errorCode")
        .isEqualTo(TeamsErrorCode.TASK_4224);
  }

  @Test
  void cursorRoundTripAndOverdueCheckWorkCorrectly() {
    LocalDateTime now = LocalDateTime.of(2026, 12, 12, 12, 0, 0);
    String cursor = TodoDomainRules.encodeCursor(now, "todo-001");
    TodoDomainRules.CursorToken token = TodoDomainRules.decodeCursor(cursor);
    assertThat(token.createTime()).isEqualTo(now);
    assertThat(token.id()).isEqualTo("todo-001");

    assertThat(TodoDomainRules.isOverdue(now.minusMinutes(1), HumanTodoStatus.OPEN, now)).isTrue();
    assertThat(TodoDomainRules.isOverdue(now.plusMinutes(1), HumanTodoStatus.OPEN, now)).isFalse();
    assertThat(TodoDomainRules.isOverdue(now.minusMinutes(1), HumanTodoStatus.DECIDED, now))
        .isFalse();
  }
}
