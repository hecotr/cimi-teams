package com.cimi.teams.mailbox.adapter;

import com.cimi.teams.bootstrap.ConditionalOnTeamsRole;
import com.cimi.teams.bootstrap.TeamsRole;
import com.cimi.teams.context.api.ContextFacade;
import com.cimi.teams.grant.api.ResourceAccess;
import com.cimi.teams.im.api.MessageIndex;
import com.cimi.teams.mailbox.api.MailboxFacade;
import com.cimi.teams.org.api.OrgFacade;
import com.cimi.teams.platform.core.error.BizException;
import com.cimi.teams.platform.core.error.CommonErrorCode;
import com.cimi.teams.task.api.TaskFacade;
import com.cimi.teams.workspace.api.ArtifactIndex;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.stereotype.Service;

@Service
@ConditionalOnTeamsRole(TeamsRole.CORE)
public class ContextTools {
  public record Hit(String kind, String id, String snippet) {}

  private final MailboxFacade mailbox;
  private final OrgFacade org;
  private final MessageIndex messages;
  private final TaskFacade tasks;
  private final ContextFacade context;
  private final ArtifactIndex artifacts;
  private final ResourceAccess grants;

  public ContextTools(
      MailboxFacade mailbox,
      OrgFacade org,
      MessageIndex messages,
      TaskFacade tasks,
      ContextFacade context,
      ArtifactIndex artifacts,
      ResourceAccess grants) {
    this.mailbox = mailbox;
    this.org = org;
    this.messages = messages;
    this.tasks = tasks;
    this.context = context;
    this.artifacts = artifacts;
    this.grants = grants;
  }

  private record Scope(
      String teamId,
      String teamMemberId,
      String conversationId,
      String taskId,
      String memberSessionId,
      String activationId) {}

  private Scope scope(String token) {
    var a = mailbox.validateMcpSessionAndGetActiveActivation(token);
    org.requireActiveTeam(a.teamId());
    if (org.findMemberById(a.teamId(), a.teamMemberId())
            .filter(
                m ->
                    "AGENT".equals(m.memberType())
                        && "ACTIVE".equals(m.status())
                        && !"OBSERVER".equals(m.teamRole()))
            .isEmpty()
        || a.conversationId() == null
        || !messages.agentCanRead(a.teamId(), a.teamMemberId(), a.conversationId()))
      throw new BizException(CommonErrorCode.COMMON_4030, "当前执行无权读取该上下文");
    // 群聊唤醒可以关联另一会话中的任务，关联本身不授予任务内容访问权。
    String task =
        a.taskId() == null
            ? null
            : tasks
                .findTaskById(a.taskId())
                .filter(
                    t ->
                        a.teamId().equals(t.teamId())
                            && a.conversationId().equals(t.conversationId())
                            && !t.archived())
                .map(t -> t.id())
                .orElse(null);
    return new Scope(
        a.teamId(),
        a.teamMemberId(),
        a.conversationId(),
        task,
        a.memberSessionId(),
        a.activationId());
  }

  @Tool(name = "get_shared_context", description = "获取当前执行的共享记忆、事实与已授权知识条目摘要")
  public List<Hit> shared(@ToolParam(description = "当前执行凭证") String authorization) {
    return knowledge(scope(authorization), "", 20);
  }

  @Tool(name = "search_context", description = "按关键词搜索当前执行可读消息、当前任务产物和共享知识，每类最多 10 条")
  public List<Hit> search(
      @ToolParam(description = "当前执行凭证") String authorization,
      @ToolParam(description = "关键词") String keyword) {
    var a = scope(authorization);
    if (keyword == null || keyword.isBlank() || keyword.length() > 128)
      throw new BizException(CommonErrorCode.COMMON_4000, "关键词长度须为 1 到 128 个字符");
    String q = keyword.strip();
    var hits = new ArrayList<Hit>();
    for (var m : messages.search(a.teamId(), a.teamMemberId(), a.conversationId(), true, q, 10))
      hits.add(new Hit("MESSAGE", m.id(), excerpt(m.text(), q)));
    if (a.taskId() != null)
      for (var item : artifacts.find(a.teamId(), List.of(a.taskId()), a.taskId(), q, 10))
        hits.add(new Hit("ARTIFACT", item.id(), item.name() + " v" + item.version()));
    hits.addAll(knowledge(a, q, 10));
    return List.copyOf(hits);
  }

  private List<Hit> knowledge(Scope a, String keyword, int limit) {
    List<Hit> hits = new ArrayList<>();
    var items = new ArrayList<>(context.listContextItems("TEAM", a.teamId()));
    if (a.taskId() != null) items.addAll(context.listContextItems("TASK", a.taskId()));
    for (var item : items) {
      String text = item.title() + " " + (item.content() == null ? "" : item.content());
      if (!text.toLowerCase(Locale.ROOT).contains(keyword.toLowerCase(Locale.ROOT))) continue;
      if ("RESOURCE".equals(item.itemType())) {
        if (a.taskId() == null
            || !"KNOWLEDGE_BASE".equals(item.refType())
            || item.refId() == null
            || item.refId().isBlank()) continue;
        var execution =
            new ResourceAccess.Execution(
                a.teamId(), a.taskId(), a.teamMemberId(), a.memberSessionId(), a.activationId());
        if (!"ALLOWED"
            .equals(
                grants.check(execution, "KNOWLEDGE_BASE", item.refId(), "read", false).status()))
          continue;
      } else if (item.refType() != null
          || item.refId() != null
          || !List.of("FACT", "DECISION", "MEMORY", "GOAL").contains(item.itemType())) continue;
      hits.add(new Hit(item.itemType(), item.id(), excerpt(text, keyword)));
      if (hits.size() == limit) break;
    }
    return List.copyOf(hits);
  }

  private static String excerpt(String text, String q) {
    int start =
        Math.max(
            0,
            Math.min(
                    text.length(),
                    text.toLowerCase(Locale.ROOT).indexOf(q.toLowerCase(Locale.ROOT)))
                - 48);
    return text.substring(start, Math.min(text.length(), start + 240));
  }
}
