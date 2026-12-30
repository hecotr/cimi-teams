package com.cimi.teams.task.domain;

import com.cimi.teams.platform.core.error.BizException;
import com.cimi.teams.platform.core.error.CommonErrorCode;

/** 任务状态机驱动命令枚举。 */
public enum TaskCommand {

  /** 从待规划置为就绪。 */
  MARK_READY,

  /** 启动任务进入进行中。 */
  START,

  /** 提交成果进入待验收。 */
  SUBMIT,

  /** 完成任务（自验收直通或人工验收通过）。 */
  COMPLETE,

  /** 驳回返工（待验收退回进行中）。 */
  REWORK,

  /** 标记阻塞。 */
  BLOCK,

  /** 解除阻塞（回到就绪）。 */
  UNBLOCK,

  /** 记录执行失败，保留任务及已有工作项。 */
  FAIL,

  /** 人工核对后继续原任务。 */
  RETRY,

  /** 暂停任务。 */
  PAUSE,

  /** 恢复任务。 */
  RESUME,

  /** 取消任务。 */
  CANCEL,

  /** 归档终态根任务。 */
  ARCHIVE;

  /**
   * 按名称解析状态机命令。
   *
   * @param raw 命令名称
   * @return 命令枚举
   */
  public static TaskCommand fromName(String raw) {
    if (raw == null || raw.isBlank()) {
      throw new BizException(CommonErrorCode.COMMON_4000, "任务状态命令不能为空");
    }
    try {
      return TaskCommand.valueOf(raw.trim().toUpperCase());
    } catch (IllegalArgumentException ex) {
      throw new BizException(CommonErrorCode.COMMON_4000, "不支持的任务状态命令: " + raw);
    }
  }
}
