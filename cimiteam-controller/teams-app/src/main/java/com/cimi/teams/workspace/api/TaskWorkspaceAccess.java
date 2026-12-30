package com.cimi.teams.workspace.api;

/** Resolves a user's authorized task scope before sharing files or acceptance decisions. */
public interface TaskWorkspaceAccess {
  record Scope(String teamId, String rootId, String workspaceId) {}

  Scope requireAccess(String taskId, String userId, boolean write);
}
