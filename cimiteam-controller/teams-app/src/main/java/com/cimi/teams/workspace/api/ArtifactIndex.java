package com.cimi.teams.workspace.api;

import java.util.Collection;
import java.util.List;

public interface ArtifactIndex {
  record Item(String id, String taskId, String name, int version) {}

  /** 仅返回产物定位信息。调用者提供已校验会话成员资格的任务集合。 */
  List<Item> find(
      String team, Collection<String> visibleTasks, String onlyTask, String keyword, int limit);
}
