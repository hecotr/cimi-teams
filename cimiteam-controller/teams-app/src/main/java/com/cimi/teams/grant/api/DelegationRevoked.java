package com.cimi.teams.grant.api;

public record DelegationRevoked(String teamId, String rootTaskId, String memberId, String actor) {}
