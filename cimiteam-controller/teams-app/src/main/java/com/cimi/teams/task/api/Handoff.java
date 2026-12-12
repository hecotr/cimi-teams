package com.cimi.teams.task.api;

import java.util.List;

public record Handoff(
    String id,
    String fromMember,
    String toMember,
    String summary,
    String progress,
    List<String> artifactVersions) {}
