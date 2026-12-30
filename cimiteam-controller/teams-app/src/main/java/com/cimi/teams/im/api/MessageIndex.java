package com.cimi.teams.im.api;

import java.util.List;

public interface MessageIndex {
  record Scope(String conversation, String team, String member, long minimumSeq) {}

  record Hit(String id, String conversation, long seq, String text) {}

  List<Scope> humanScopes(String team, String user, String member);

  boolean agentCanRead(String team, String member, String conversation);

  List<Hit> search(
      String team, String member, String conversation, boolean agent, String keyword, int limit);
}
