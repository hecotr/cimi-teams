package com.cimi.teams.iam.domain;

import com.cimi.teams.platform.core.error.BizException;
import com.cimi.teams.platform.core.error.CommonErrorCode;

/**
 * 平台用户账号状态枚举。
 *
 * <p>对应 {@code iam_user.status}，采用英文大写字符串落库。
 */
public enum UserStatus {

  /** 正常活跃状态，可登录与参与协作。 */
  ACTIVE,

  /** 已停用状态，禁止登录、签发/核销 WS 票据及继续协作。 */
  DISABLED;

  /**
   * 判断当前状态是否为活跃状态。
   *
   * @return {@code true} 表示活跃
   */
  public boolean isActive() {
    return this == ACTIVE;
  }

  /**
   * 解析状态编码字符串（忽略前后空白与大小写）。
   *
   * @param code 状态编码
   * @return 对应枚举值
   * @throws BizException 状态编码为空或非法时抛出 {@link CommonErrorCode#COMMON_4000}
   */
  public static UserStatus fromCode(String code) {
    if (code == null || code.isBlank()) {
      throw new BizException(CommonErrorCode.COMMON_4000, "用户状态不能为空");
    }
    try {
      return UserStatus.valueOf(code.trim().toUpperCase());
    } catch (IllegalArgumentException ex) {
      throw new BizException(CommonErrorCode.COMMON_4000, "无效的用户状态: " + code);
    }
  }
}
