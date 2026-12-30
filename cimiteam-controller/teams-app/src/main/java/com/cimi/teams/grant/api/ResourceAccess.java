package com.cimi.teams.grant.api;

public interface ResourceAccess {
  record Execution(String team, String task, String member, String session, String activation) {}

  record Decision(String status, String grantId, String todoId) {}

  Decision check(
      Execution execution, String kind, String resource, String operation, boolean request);
}
