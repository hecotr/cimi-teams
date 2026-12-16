package com.cimi.teams.context.api;

/**
 * 新增共享上下文条目命令（CX-001）。
 *
 * @param scopeType 作用域类型（{@code CONVERSATION}/{@code TEAM}/{@code TASK}/{@code SESSION}，必填）
 * @param scopeId 作用域实体 ID（必填）
 * @param itemType 条目类型（{@code GOAL}/{@code DECISION}/{@code FACT}/{@code ARTIFACT_REF}/{@code
 *     MEMORY}/{@code RESOURCE}，必填）
 * @param title 条目标题（必填，最大 256 字符）
 * @param content 条目正文（必填）
 * @param refType 关联业务对象类型（可选）
 * @param refId 关联业务对象 ID（可选）
 */
public record AddContextItemCommand(
    String scopeType,
    String scopeId,
    String itemType,
    String title,
    String content,
    String refType,
    String refId) {}
