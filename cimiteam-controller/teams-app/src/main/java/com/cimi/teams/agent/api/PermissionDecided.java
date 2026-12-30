package com.cimi.teams.agent.api;

/** Minimal decision facts. Tool arguments and rule patterns stay in the owning module. */
public record PermissionDecided(
    String id, String activationId, String decision, String source, String decidedBy) {}
