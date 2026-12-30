package com.cimi.teams.im.domain;

/**
 * 未读数计算结果值对象（遵循 99 上限规则，IM-003 / IM-032）。
 *
 * @param count 展示未读数（范围 {@code 0..99}）
 * @param overflow 是否超过 99（超过时 {@code count=99} 且 {@code overflow=true}）
 */
public record UnreadCount(int count, boolean overflow) {}
