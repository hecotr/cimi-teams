package com.cimi.teams.im.api;

import java.util.List;

/**
 * 消息分页结果 DTO（严格落实 R2 {@code nextSeq} 规则）。
 *
 * @param items 当前页消息列表
 * @param nextSeq 已扫描到的最大序号（仅 {@code afterSeq} 模式与默认模式返回；{@code beforeSeq} 模式为 {@code null}，R2）
 * @param hasMore 是否还有更多消息
 * @param lastSeq 会话当前最新序号
 */
public record MessagePageDto(List<MessageDto> items, Long nextSeq, boolean hasMore, long lastSeq) {}
