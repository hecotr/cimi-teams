package com.cimi.teams.integration.api;

import java.util.List;
import java.util.Optional;

/** Version references for an active member's rework task. Does not grant file access. */
public interface ReworkReader {
  record Verification(String id, List<String> inputs) {}

  record Plan(
      String sourceLinkId, List<String> affectedVersionIds, List<Verification> verifications) {}

  Optional<Plan> forTask(String teamId, String taskId);
}
