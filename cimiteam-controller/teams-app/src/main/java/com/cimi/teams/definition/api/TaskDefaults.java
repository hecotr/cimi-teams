package com.cimi.teams.definition.api;

public record TaskDefaults(String completionCriteria, String acceptanceMode) {
  public TaskDefaults {
    if (acceptanceMode == null || acceptanceMode.isBlank()) acceptanceMode = "SELF";
  }
}
