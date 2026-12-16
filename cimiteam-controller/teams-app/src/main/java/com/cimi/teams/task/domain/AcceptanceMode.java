package com.cimi.teams.task.domain;

import com.cimi.teams.platform.core.error.BizException;
import com.cimi.teams.platform.core.error.CommonErrorCode;

/** 任务验收方式枚举（一期支持 {@code SELF} 与 {@code MANUAL}）。 */
public enum AcceptanceMode {

  /** 自主完成：提交成果即直接进入 {@code COMPLETED}。 */
  SELF,

  /** 人工验收：提交成果必须绑定产物版本并进入 {@code IN_REVIEW}。 */
  MANUAL;

  /**
   * 按名称解析验收方式；为空时默认返回 {@link #SELF}。
   *
   * @param raw 验收方式字符串
   * @return 验收方式枚举
   */
  public static AcceptanceMode fromName(String raw) {
    if (raw == null || raw.isBlank()) {
      return SELF;
    }
    try {
      return AcceptanceMode.valueOf(raw.trim().toUpperCase());
    } catch (IllegalArgumentException ex) {
      throw new BizException(CommonErrorCode.COMMON_4000, "不支持的验收方式: " + raw);
    }
  }
}
