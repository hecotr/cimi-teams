package com.cimi.teams.context.api;

/**
 * 写入或更新会话分段摘要命令（CX-002）。
 *
 * @param conversationId 所属会话 ID（必填）
 * @param fromSeq 起始消息序号（须大于等于 1）
 * @param toSeq 结束消息序号（须大于等于 {@code fromSeq}）
 * @param summary 摘要正文（必填）
 * @param model 生成摘要的模型标识（可选）
 */
public record UpsertContextSummaryCommand(
    String conversationId, long fromSeq, long toSeq, String summary, String model) {}
