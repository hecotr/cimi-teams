package com.cimi.teams.task.domain;

import com.cimi.teams.platform.core.error.BizException;
import com.cimi.teams.platform.core.error.CommonErrorCode;

public record StageProgress(int position, int revision, boolean approved) {
  public StageProgress approve() {
    if (approved) throw new BizException(CommonErrorCode.COMMON_4090, "本阶段已批准");
    return new StageProgress(position, revision + 1, true);
  }

  public StageProgress advance(int size, boolean approvalRequired, boolean childrenReady) {
    if (position + 1 >= size || (approvalRequired && !approved) || !childrenReady)
      throw new BizException(CommonErrorCode.COMMON_4090, "阶段门禁未通过或已到末阶段");
    return new StageProgress(position + 1, revision + 1, false);
  }

  public StageProgress rollback() {
    if (position == 0) throw new BizException(CommonErrorCode.COMMON_4090, "已在首阶段");
    return new StageProgress(position - 1, revision + 1, false);
  }
}
