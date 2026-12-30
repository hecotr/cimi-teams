package com.cimi.teams.task.api;

import java.util.List;

public interface TaskWorkflow {
  record Root(String id, String versionId) {}

  java.util.Optional<Root> rootForConversation(String team, String conversation);

  List<String> reviewers(String taskId);
}
