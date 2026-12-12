package com.cimi.teams.context.api;

import java.time.LocalDateTime;

/**
 * 会话分段摘要数据传输对象（对应 {@code ctx_summary}，CX-002）。
 *
 * @param id 摘要主键 ID
 * @param conversationId 所属会话 ID
 * @param fromSeq 摘要覆盖的起始消息序号（含）
 * @param toSeq 摘要覆盖的结束消息序号（含）
 * @param summary 摘要正文
 * @param model 生成该摘要的模型标识
 * @param superseded 是否已被更大范围的新摘要替代
 * @param createTime 创建时间（北京时间）
 * @param updateTime 最后更新时间（北京时间）
 */
public record ContextSummaryDto(
    String id,
    String conversationId,
    long fromSeq,
    long toSeq,
    String summary,
    String model,
    boolean superseded,
    LocalDateTime createTime,
    LocalDateTime updateTime) {}
