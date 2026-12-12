package com.cimi.teams.task.api;

import java.util.List;

public interface TaskWorkflow {
  List<String> reviewers(String taskId);
}
