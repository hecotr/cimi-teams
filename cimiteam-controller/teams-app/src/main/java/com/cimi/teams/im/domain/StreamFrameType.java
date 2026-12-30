package com.cimi.teams.im.domain;

/** Agent 流式输出帧类型枚举（{@code phase1-api.md §17.4}，R5/R6）。 */
public enum StreamFrameType {
  /** 开始流式输出。 */
  STREAM_START,
  /** 增量文本片段。 */
  STREAM_DELTA,
  /** 工具调用进度。 */
  STREAM_TOOL,
  /** Agent 执行计划。 */
  STREAM_PLAN,
  /** 流式正常结束。 */
  STREAM_END,
  /** 流式中断/中止。 */
  STREAM_ABORT
}
