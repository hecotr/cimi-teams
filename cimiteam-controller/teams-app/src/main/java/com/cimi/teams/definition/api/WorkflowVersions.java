package com.cimi.teams.definition.api;

import java.util.List;

public interface WorkflowVersions {
  record TaskPolicy(java.util.Map<String, List<String>> autonomy, TaskDefaults defaults) {}

  TaskPolicy taskPolicy(String versionId);

  Roundtable roundtable(String id);

  List<Stage> stages(String versionId);

  List<String> reviewers(String id);
}
