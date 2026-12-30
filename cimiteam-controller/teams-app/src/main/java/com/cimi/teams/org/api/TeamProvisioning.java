package com.cimi.teams.org.api;

import java.util.List;
import java.util.Map;

public interface TeamProvisioning {
  record Slot(String key, String type, String displayName, String responsibility, boolean leader) {}

  record Created(String teamId, Map<String, String> memberIds) {}

  Created create(
      String project, String name, String actor, List<Slot> slots, Map<String, String> bindings);

  TeamSummaryDto confirm(String team, String actor);
}
