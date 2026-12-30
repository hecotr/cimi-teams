package com.cimi.teams.grant.api;

import java.util.List;

public interface GrantAdministration {
  enum Type {
    TEAM,
    DELEGATION
  }

  record Entry(
      Type type, String id, String teamId, String resource, String operation, String ownerId) {}

  List<Entry> active();

  void revoke(Type type, String id, String team, String actor);
}
