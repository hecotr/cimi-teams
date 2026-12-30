package com.cimi.teams.mailbox.api;

import java.time.LocalDateTime;

/**
 * Activation 状态时间线条目（R23）。
 *
 * @param status 阶段状态（如 {@code CLAIMED} / {@code RUNNING} / {@code SUCCEEDED}）
 * @param at 阶段时间戳（北京时间）
 */
public record ActivationTimelineEntryDto(String status, LocalDateTime at) {}
