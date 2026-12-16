package com.cimi.teams.project.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.cimi.teams.platform.core.error.BizException;
import com.cimi.teams.platform.core.error.CommonErrorCode;
import com.cimi.teams.platform.core.error.TeamsErrorCode;
import org.junit.jupiter.api.Test;

/** {@link ProjectDomainRules} 及领域枚举单元测试。 */
class ProjectDomainRulesTest {

  @Test
  void normalizeAndValidateCodeAcceptsValidCodesAndUppercases() {
    assertThat(ProjectDomainRules.normalizeAndValidateCode(" conn-auth_01 "))
        .isEqualTo("CONN-AUTH_01");
    assertThat(ProjectDomainRules.normalizeAndValidateCode("A1")).isEqualTo("A1");
  }

  @Test
  void normalizeAndValidateCodeRejectsBlankOrInvalidFormat() {
    assertThatThrownBy(() -> ProjectDomainRules.normalizeAndValidateCode("  "))
        .isInstanceOf(BizException.class)
        .extracting(ex -> ((BizException) ex).getErrorCode())
        .isEqualTo(CommonErrorCode.COMMON_4000);

    assertThatThrownBy(() -> ProjectDomainRules.normalizeAndValidateCode("1INVALID"))
        .isInstanceOf(BizException.class)
        .extracting(ex -> ((BizException) ex).getErrorCode())
        .isEqualTo(CommonErrorCode.COMMON_4000);

    assertThatThrownBy(() -> ProjectDomainRules.normalizeAndValidateCode("A"))
        .isInstanceOf(BizException.class)
        .extracting(ex -> ((BizException) ex).getErrorCode())
        .isEqualTo(CommonErrorCode.COMMON_4000);

    assertThatThrownBy(() -> ProjectDomainRules.normalizeAndValidateCode("BAD CODE!"))
        .isInstanceOf(BizException.class)
        .extracting(ex -> ((BizException) ex).getErrorCode())
        .isEqualTo(CommonErrorCode.COMMON_4000);
  }

  @Test
  void validateNameTrimsAndRejectsBlankOrTooLong() {
    assertThat(ProjectDomainRules.validateName("  连接器授权改造  ")).isEqualTo("连接器授权改造");

    assertThatThrownBy(() -> ProjectDomainRules.validateName(""))
        .isInstanceOf(BizException.class)
        .extracting(ex -> ((BizException) ex).getErrorCode())
        .isEqualTo(CommonErrorCode.COMMON_4000);

    String tooLong = "a".repeat(ProjectDomainRules.PROJECT_NAME_MAX_LENGTH + 1);
    assertThatThrownBy(() -> ProjectDomainRules.validateName(tooLong))
        .isInstanceOf(BizException.class)
        .extracting(ex -> ((BizException) ex).getErrorCode())
        .isEqualTo(CommonErrorCode.COMMON_4000);
  }

  @Test
  void validateDescriptionAllowsNullAndRejectsTooLong() {
    assertThatCode(() -> ProjectDomainRules.validateDescription(null)).doesNotThrowAnyException();
    String tooLong = "d".repeat(ProjectDomainRules.PROJECT_DESCRIPTION_MAX_LENGTH + 1);
    assertThatThrownBy(() -> ProjectDomainRules.validateDescription(tooLong))
        .isInstanceOf(BizException.class)
        .extracting(ex -> ((BizException) ex).getErrorCode())
        .isEqualTo(CommonErrorCode.COMMON_4000);
  }

  @Test
  void requireActiveBlocksArchivedProject() {
    assertThatCode(() -> ProjectDomainRules.requireActive(ProjectStatus.ACTIVE, "prj1"))
        .doesNotThrowAnyException();

    assertThatThrownBy(() -> ProjectDomainRules.requireActive(ProjectStatus.ARCHIVED, "prj1"))
        .isInstanceOf(BizException.class)
        .extracting(ex -> ((BizException) ex).getErrorCode())
        .isEqualTo(CommonErrorCode.COMMON_4221);
  }

  @Test
  void requireCanArchiveRejectsWhenActiveTeamsExistOrAlreadyArchived() {
    assertThatCode(() -> ProjectDomainRules.requireCanArchive(ProjectStatus.ACTIVE, 0))
        .doesNotThrowAnyException();

    assertThatThrownBy(() -> ProjectDomainRules.requireCanArchive(ProjectStatus.ACTIVE, 2))
        .isInstanceOf(BizException.class)
        .extracting(ex -> ((BizException) ex).getErrorCode())
        .isEqualTo(TeamsErrorCode.PRJ_4221);

    assertThatThrownBy(() -> ProjectDomainRules.requireCanArchive(ProjectStatus.ARCHIVED, 0))
        .isInstanceOf(BizException.class)
        .extracting(ex -> ((BizException) ex).getErrorCode())
        .isEqualTo(CommonErrorCode.COMMON_4221);
  }

  @Test
  void requireRemainingOwnerPreventsRemovingOrDemotingLastOwner() {
    assertThatCode(
            () -> ProjectDomainRules.requireRemainingOwnerOnRemoval(ProjectMemberRole.OWNER, 2))
        .doesNotThrowAnyException();
    assertThatCode(
            () -> ProjectDomainRules.requireRemainingOwnerOnRemoval(ProjectMemberRole.MEMBER, 1))
        .doesNotThrowAnyException();

    assertThatThrownBy(
            () -> ProjectDomainRules.requireRemainingOwnerOnRemoval(ProjectMemberRole.OWNER, 1))
        .isInstanceOf(BizException.class)
        .extracting(ex -> ((BizException) ex).getErrorCode())
        .isEqualTo(CommonErrorCode.COMMON_4221);

    assertThatThrownBy(
            () ->
                ProjectDomainRules.requireRemainingOwnerOnRoleChange(
                    ProjectMemberRole.OWNER, ProjectMemberRole.ADMIN, 1))
        .isInstanceOf(BizException.class)
        .extracting(ex -> ((BizException) ex).getErrorCode())
        .isEqualTo(CommonErrorCode.COMMON_4221);

    assertThatCode(
            () ->
                ProjectDomainRules.requireRemainingOwnerOnRoleChange(
                    ProjectMemberRole.OWNER, ProjectMemberRole.OWNER, 1))
        .doesNotThrowAnyException();
  }

  @Test
  void requireVersionMatchThrowsConflictWithCurrentVersion() {
    assertThatCode(() -> ProjectDomainRules.requireVersionMatch(3, 3)).doesNotThrowAnyException();
    assertThatCode(() -> ProjectDomainRules.requireVersionMatch(3, null))
        .doesNotThrowAnyException();

    assertThatThrownBy(() -> ProjectDomainRules.requireVersionMatch(3, 2))
        .isInstanceOf(BizException.class)
        .satisfies(
            ex -> {
              BizException biz = (BizException) ex;
              assertThat(biz.getErrorCode()).isEqualTo(CommonErrorCode.COMMON_4090);
              assertThat(biz.getDetails()).containsEntry("currentVersion", 3);
            });
  }

  @Test
  void enumsParseCaseInsensitivelyAndRejectUnknown() {
    assertThat(ProjectStatus.fromCode("active")).isEqualTo(ProjectStatus.ACTIVE);
    assertThat(ProjectMemberRole.fromCode("owner")).isEqualTo(ProjectMemberRole.OWNER);
    assertThat(ProjectMemberRole.OWNER.canManageProject()).isTrue();
    assertThat(ProjectMemberRole.ADMIN.canManageProject()).isTrue();
    assertThat(ProjectMemberRole.MEMBER.canManageProject()).isFalse();

    assertThatThrownBy(() -> ProjectStatus.fromCode("UNKNOWN"))
        .isInstanceOf(BizException.class)
        .extracting(ex -> ((BizException) ex).getErrorCode())
        .isEqualTo(CommonErrorCode.COMMON_4000);

    assertThatThrownBy(() -> ProjectMemberRole.fromCode("GUEST"))
        .isInstanceOf(BizException.class)
        .extracting(ex -> ((BizException) ex).getErrorCode())
        .isEqualTo(CommonErrorCode.COMMON_4000);
  }
}
