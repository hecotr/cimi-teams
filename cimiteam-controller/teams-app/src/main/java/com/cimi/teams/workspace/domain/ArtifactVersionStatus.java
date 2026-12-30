package com.cimi.teams.workspace.domain;

import com.cimi.teams.platform.core.error.BizException;
import com.cimi.teams.platform.core.error.CommonErrorCode;
import com.cimi.teams.platform.statemachine.StateMachine;
import java.util.Locale;

/**
 * 产物版本状态枚举（{@code phase1-db-schema.md §13.6}，R30）。
 *
 * <p>内置不可变 {@link StateMachine}，严格约束状态转换仅允许 {@code PUBLISHED → ACCEPTED} 或 {@code PUBLISHED →
 * REJECTED}；终态 {@link #ACCEPTED} 与 {@link #REJECTED} 不允许再次流转。
 */
public enum ArtifactVersionStatus {

  /** 已发布，待验收。 */
  PUBLISHED,

  /** 已验收通过（终态）。 */
  ACCEPTED,

  /** 已验收驳回（终态）。 */
  REJECTED;

  /** 产物版本不可变状态机单例。 */
  private static final StateMachine<ArtifactVersionStatus, ArtifactVersionCommand, Void>
      STATE_MACHINE =
          StateMachine.<ArtifactVersionStatus, ArtifactVersionCommand, Void>builder()
              .invalidTransitionErrorCode(CommonErrorCode.COMMON_4221)
              .addTransition(PUBLISHED, ArtifactVersionCommand.ACCEPT, ACCEPTED)
              .addTransition(PUBLISHED, ArtifactVersionCommand.REJECT, REJECTED)
              .build();

  /**
   * 执行产物版本状态转换。
   *
   * @param command 转换命令（{@link ArtifactVersionCommand#ACCEPT} 或 {@link
   *     ArtifactVersionCommand#REJECT}）
   * @return 转换后的目标状态
   * @throws BizException 当前状态不允许执行该命令时抛出 {@code COMMON_4221}
   */
  public ArtifactVersionStatus transition(ArtifactVersionCommand command) {
    return STATE_MACHINE.fire(this, command, null).toState();
  }

  /**
   * 判断当前状态是否允许执行指定命令。
   *
   * @param command 转换命令
   * @return 允许转换返回 {@code true}
   */
  public boolean canTransition(ArtifactVersionCommand command) {
    return STATE_MACHINE.canFire(this, command, null);
  }

  /**
   * 按编码解析产物版本状态（忽略大小写）。
   *
   * @param code 状态编码
   * @return 对应的 {@link ArtifactVersionStatus}
   * @throws BizException 编码非法时抛出 {@code COMMON_4000}
   */
  public static ArtifactVersionStatus fromCode(String code) {
    if (code == null || code.isBlank()) {
      throw new BizException(CommonErrorCode.COMMON_4000, "产物版本状态不能为空");
    }
    try {
      return ArtifactVersionStatus.valueOf(code.trim().toUpperCase(Locale.ROOT));
    } catch (IllegalArgumentException ex) {
      throw new BizException(CommonErrorCode.COMMON_4000, "非法的产物版本状态: " + code);
    }
  }
}
