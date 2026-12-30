package com.cimi.teams.router.api;

/** 在下一位入队前撤销上一位未领取的圆桌待办。 */
public record RoundtableTurnClosed(String sessionId) {}
