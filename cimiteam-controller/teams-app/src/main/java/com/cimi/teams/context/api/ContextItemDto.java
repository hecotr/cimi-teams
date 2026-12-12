package com.cimi.teams.context.api;

import java.time.LocalDateTime;

/**
 * 共享上下文条目数据传输对象（对应 {@code ctx_item}，CX-001）。
 *
 * @param id 条目主键 ID
 * @param scopeType 作用域类型（{@code CONVERSATION}/{@code TEAM}/{@code TASK}/{@code SESSION}）
 * @param scopeId 作用域实体 ID
 * @param itemType 条目类型（{@code GOAL}/{@code DECISION}/{@code FACT}/{@code ARTIFACT_REF}/{@code
 *     MEMORY}/{@code RESOURCE}）
 * @param title 条目标题
 * @param content 条目正文
 * @param refType 关联业务对象类型（可选）
 * @param refId 关联业务对象 ID（可选）
 * @param version 条目版本号
 * @param createTime 创建时间（北京时间）
 * @param updateTime 最后更新时间（北京时间）
 */
public record ContextItemDto(
    String id,
    String scopeType,
    String scopeId,
    String itemType,
    String title,
    String content,
    String refType,
    String refId,
    int version,
    LocalDateTime createTime,
    LocalDateTime updateTime) {}
