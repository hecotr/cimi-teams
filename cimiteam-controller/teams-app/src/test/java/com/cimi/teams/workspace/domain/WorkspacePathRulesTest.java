package com.cimi.teams.workspace.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.cimi.teams.platform.core.error.BizException;
import com.cimi.teams.platform.core.error.CommonErrorCode;
import com.cimi.teams.platform.core.error.TeamsErrorCode;
import java.time.LocalDateTime;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** {@link WorkspacePathRules} 路径安全校验、文件锁过期与持有者规则单元测试。 */
class WorkspacePathRulesTest {

  @Test
  void normalizeFilePathNormalizesSlashesAndRejectsTraversal() {
    assertThat(WorkspacePathRules.normalizeFilePath("docs/design.md")).isEqualTo("/docs/design.md");
    assertThat(WorkspacePathRules.normalizeFilePath("/docs///sub//design.md"))
        .isEqualTo("/docs/sub/design.md");
    assertThat(WorkspacePathRules.normalizeFilePath("  /members/m1/output.txt  "))
        .isEqualTo("/members/m1/output.txt");

    assertThatThrownBy(() -> WorkspacePathRules.normalizeFilePath("../etc/passwd"))
        .isInstanceOf(BizException.class)
        .satisfies(
            ex ->
                assertThat(((BizException) ex).getErrorCode())
                    .isEqualTo(CommonErrorCode.COMMON_4000));

    assertThatThrownBy(() -> WorkspacePathRules.normalizeFilePath("/docs/../../secret.txt"))
        .isInstanceOf(BizException.class)
        .satisfies(
            ex ->
                assertThat(((BizException) ex).getErrorCode())
                    .isEqualTo(CommonErrorCode.COMMON_4000));

    assertThatThrownBy(() -> WorkspacePathRules.normalizeFilePath("/docs/%2e%2e/secret.txt"))
        .isInstanceOf(BizException.class)
        .satisfies(
            ex ->
                assertThat(((BizException) ex).getErrorCode())
                    .isEqualTo(CommonErrorCode.COMMON_4000));

    assertThatThrownBy(() -> WorkspacePathRules.normalizeFilePath("/"))
        .isInstanceOf(BizException.class)
        .satisfies(
            ex ->
                assertThat(((BizException) ex).getErrorCode())
                    .isEqualTo(CommonErrorCode.COMMON_4000));

    assertThatThrownBy(() -> WorkspacePathRules.normalizeFilePath("/docs/file\0.txt"))
        .isInstanceOf(BizException.class)
        .satisfies(
            ex ->
                assertThat(((BizException) ex).getErrorCode())
                    .isEqualTo(CommonErrorCode.COMMON_4000));
  }

  @Test
  void normalizeDirectoryPathAllowsRootAndTrimsTrailingSlash() {
    assertThat(WorkspacePathRules.normalizeDirectoryPath(null)).isEqualTo("/");
    assertThat(WorkspacePathRules.normalizeDirectoryPath("")).isEqualTo("/");
    assertThat(WorkspacePathRules.normalizeDirectoryPath("/")).isEqualTo("/");
    assertThat(WorkspacePathRules.normalizeDirectoryPath("/docs/sub/")).isEqualTo("/docs/sub");
  }

  @Test
  void lockAcquisitionRejectsActiveLockByOtherAndAllowsRenewalOrExpiredTakeover() {
    LocalDateTime now = LocalDateTime.of(2026, 12, 12, 10, 0, 0);
    LocalDateTime future = now.plusMinutes(5);
    LocalDateTime past = now.minusSeconds(1);

    // 已被他人持有且未过期 → 抛出 WSP_4231
    assertThatThrownBy(
            () ->
                WorkspacePathRules.assertLockCanBeAcquired(
                    FileLockStatus.HELD,
                    "member-a",
                    future,
                    "member-b",
                    now,
                    Map.of("lockId", "lock-1")))
        .isInstanceOf(BizException.class)
        .satisfies(
            ex -> {
              BizException biz = (BizException) ex;
              assertThat(biz.getErrorCode()).isEqualTo(TeamsErrorCode.WSP_4231);
              assertThat(biz.getDetails()).containsKey("lock");
            });

    // 同一持有者续期 → 允许
    WorkspacePathRules.assertLockCanBeAcquired(
        FileLockStatus.HELD, "member-a", future, "member-a", now, Map.of());

    // 已过期 → 允许他人接管
    WorkspacePathRules.assertLockCanBeAcquired(
        FileLockStatus.HELD, "member-a", past, "member-b", now, Map.of());
  }

  @Test
  void lockReleaseAllowsHolderOrTeamAdminAndRejectsOthers() {
    WorkspacePathRules.assertLockCanBeReleased(FileLockStatus.HELD, "m1", "m1", false);
    WorkspacePathRules.assertLockCanBeReleased(FileLockStatus.HELD, "m1", "m2", true);

    assertThatThrownBy(
            () ->
                WorkspacePathRules.assertLockCanBeReleased(FileLockStatus.HELD, "m1", "m2", false))
        .isInstanceOf(BizException.class)
        .satisfies(
            ex ->
                assertThat(((BizException) ex).getErrorCode())
                    .isEqualTo(CommonErrorCode.COMMON_4030));

    assertThatThrownBy(
            () ->
                WorkspacePathRules.assertLockCanBeReleased(
                    FileLockStatus.RELEASED, "m1", "m1", false))
        .isInstanceOf(BizException.class)
        .satisfies(
            ex ->
                assertThat(((BizException) ex).getErrorCode())
                    .isEqualTo(CommonErrorCode.COMMON_4221));
  }

  @Test
  void validateFileSizeAndLockTtlEnforceBounds() {
    assertThat(WorkspacePathRules.validateLockTtl(null))
        .isEqualTo(WorkspacePathRules.DEFAULT_LOCK_TTL_SECONDS);
    assertThat(WorkspacePathRules.validateLockTtl(600)).isEqualTo(600);

    assertThatThrownBy(() -> WorkspacePathRules.validateLockTtl(5))
        .isInstanceOf(BizException.class)
        .satisfies(
            ex ->
                assertThat(((BizException) ex).getErrorCode())
                    .isEqualTo(CommonErrorCode.COMMON_4000));

    assertThatThrownBy(() -> WorkspacePathRules.validateLockTtl(3600))
        .isInstanceOf(BizException.class)
        .satisfies(
            ex ->
                assertThat(((BizException) ex).getErrorCode())
                    .isEqualTo(CommonErrorCode.COMMON_4000));

    assertThatThrownBy(
            () ->
                WorkspacePathRules.validateFileSize(
                    WorkspacePathRules.MAX_UPLOAD_SIZE_BYTES + 1,
                    WorkspacePathRules.MAX_UPLOAD_SIZE_BYTES))
        .isInstanceOf(BizException.class)
        .satisfies(
            ex ->
                assertThat(((BizException) ex).getErrorCode()).isEqualTo(TeamsErrorCode.FILE_4221));
  }
}
