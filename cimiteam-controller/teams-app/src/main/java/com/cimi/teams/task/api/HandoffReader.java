package com.cimi.teams.task.api;

import java.util.Optional;

public interface HandoffReader {
  Optional<Handoff> latestFor(String taskId, String member);
}
