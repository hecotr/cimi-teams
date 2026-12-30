package com.cimi.teams.search.application;

import com.cimi.teams.im.api.MessageIndex;
import com.cimi.teams.org.api.OrgFacade;
import com.cimi.teams.platform.core.error.BizException;
import com.cimi.teams.platform.core.error.CommonErrorCode;
import com.cimi.teams.search.domain.SearchFilterPolicy;
import com.cimi.teams.task.api.TaskFacade;
import com.cimi.teams.workspace.api.ArtifactIndex;
import java.util.*;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;

@Service
public class GlobalSearch {
  public record Result(
      String kind,
      String teamId,
      String id,
      String label,
      String conversationId,
      Long seq,
      String taskId) {}

  private final OrgFacade org;
  private final MessageIndex messages;
  private final TaskFacade tasks;
  private final ArtifactIndex artifacts;

  public GlobalSearch(
      OrgFacade org, MessageIndex messages, TaskFacade tasks, ArtifactIndex artifacts) {
    this.org = org;
    this.messages = messages;
    this.tasks = tasks;
    this.artifacts = artifacts;
  }

  public List<Result> search(String user, String raw, Integer requested) {
    String q = SearchFilterPolicy.normalizeKeyword(raw);
    if (q == null || q.length() > 128)
      throw new BizException(CommonErrorCode.COMMON_4000, "关键词长度须为 1 到 128 个字符");
    int limit = SearchFilterPolicy.normalizeLimit(requested);
    List<Result> results = new ArrayList<>();
    for (String team : org.activeTeamIds(user)) {
      var info = org.findTeamById(team).filter(t -> "ACTIVE".equals(t.status()));
      var me = org.findHumanMember(team, user).filter(m -> "ACTIVE".equals(m.status()));
      if (info.isEmpty() || me.isEmpty()) continue;
      String member = me.get().id();
      if (matches(info.get().name(), q))
        results.add(new Result("TEAM", team, team, info.get().name(), null, null, null));
      if (results.size() == limit) break;
      for (var m : org.listActiveMembers(team)) {
        if (matches(m.displayName(), q))
          results.add(new Result("MEMBER", team, m.id(), m.displayName(), null, null, null));
        if (results.size() == limit) return List.copyOf(results);
      }
      var conversations =
          messages.humanScopes(team, user, member).stream()
              .map(MessageIndex.Scope::conversation)
              .collect(Collectors.toSet());
      Set<String> visibleTasks = new HashSet<>();
      for (var t : tasks.listTasksByTeam(team)) {
        if (!conversations.contains(t.conversationId())) continue;
        visibleTasks.add(t.id());
        if (matches(t.title(), q) || matches(t.description(), q))
          results.add(
              new Result("TASK", team, t.id(), t.title(), t.conversationId(), null, t.id()));
        if (results.size() == limit) return List.copyOf(results);
      }
      for (var a : artifacts.find(team, visibleTasks, null, q, limit - results.size())) {
        results.add(
            new Result(
                "ARTIFACT",
                team,
                a.id(),
                a.name() + " v" + a.version(),
                null,
                null,
                visibleTasks.contains(a.taskId()) ? a.taskId() : null));
      }
      if (results.size() == limit) break;
      for (var m : messages.search(team, member, null, false, q, limit - results.size())) {
        results.add(
            new Result(
                "MESSAGE",
                team,
                m.id(),
                SearchFilterPolicy.buildSnippet(m.text(), q),
                m.conversation(),
                m.seq(),
                null));
      }
      if (results.size() == limit) break;
    }
    return List.copyOf(results);
  }

  private static boolean matches(String text, String q) {
    return text != null && text.toLowerCase(Locale.ROOT).contains(q.toLowerCase(Locale.ROOT));
  }
}
