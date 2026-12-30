package com.cimi.teams.im.api;

import com.cimi.teams.platform.core.error.BizException;
import com.cimi.teams.platform.core.error.CommonErrorCode;

/** 人机参与方式只收紧已有授权。没有显式选择的旧消息与任务沿用共同推进。 */
public enum ParticipationMode {
  CONSULT,
  COLLABORATE,
  AUTONOMOUS,
  REVIEW;

  public static ParticipationMode parse(Object value) {
    if (value == null) return COLLABORATE;
    if (value instanceof String name) {
      for (var mode : values()) if (mode.name().equals(name)) return mode;
    }
    throw new BizException(CommonErrorCode.COMMON_4000, "未知的参与方式");
  }

  public boolean readOnly() {
    return this == CONSULT || this == REVIEW;
  }

  public void requireWrite() {
    if (readOnly()) throw new BizException(CommonErrorCode.COMMON_4030, "咨询与评审只允许读取和答复");
  }

  /** 合并待办时，任一只读触发都限制整个批次；只有全体明确允许才保留自治。 */
  public ParticipationMode intersect(ParticipationMode other) {
    if (this == CONSULT || other == CONSULT) return CONSULT;
    if (this == REVIEW || other == REVIEW) return REVIEW;
    return this == AUTONOMOUS && other == AUTONOMOUS ? AUTONOMOUS : COLLABORATE;
  }
}
