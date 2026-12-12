package com.cimi.teams.definition.api;

import java.util.List;

public interface WorkflowVersions {
  List<Stage> stages(String versionId);

  List<String> reviewers(String id);
}
