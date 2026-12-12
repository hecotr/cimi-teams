package com.cimi.teams.definition.api;

public record Stage(
    String name, boolean approvalRequired, boolean allChildrenCompleted, String exitHook) {
  public Stage(String name, boolean approvalRequired, boolean allChildrenCompleted) {
    this(name, approvalRequired, allChildrenCompleted, null);
  }
}
