package com.cimi.teams.definition.api;

/**
 * 防循环与频控 Guard 策略对外 DTO（CD-008）。
 *
 * @param maxChainDepth 最大链式唤醒深度
 * @param maxPingPongTurns 时间窗内两个成员间允许的最大往返轮次
 * @param pingPongWindowSeconds 往返检测滑动时间窗（秒）
 * @param maxConcurrentTurnsPerTeam 单团队允许的最大并发 Agent Turn 数
 * @param debounceWindowMs 普通聊天消息触发的防抖合并窗口（毫秒）
 */
public record GuardPolicyDto(
    int maxChainDepth,
    int maxPingPongTurns,
    int pingPongWindowSeconds,
    int maxConcurrentTurnsPerTeam,
    long debounceWindowMs) {}
