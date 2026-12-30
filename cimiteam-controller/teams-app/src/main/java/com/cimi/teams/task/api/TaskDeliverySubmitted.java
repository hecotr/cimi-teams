package com.cimi.teams.task.api;

import java.util.List;

/** Exact artifact inputs submitted when a root task completes. */
public record TaskDeliverySubmitted(String taskId, List<String> artifactVersionIds) {}
