package com.cimi.teams.integration.application;

import com.cimi.teams.im.api.ImFacade;
import com.cimi.teams.im.api.MentionInput;
import com.cimi.teams.im.api.SendMessageCommand;
import com.cimi.teams.org.api.OrgFacade;
import com.cimi.teams.platform.core.id.IdGenerator;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

@Service
public class FeishuBridge {
  private final JdbcTemplate db;
  private final ObjectMapper json;
  private final OrgFacade org;
  private final ImFacade im;
  private static final Pattern TAG = Pattern.compile("@_user_[0-9]+");

  public FeishuBridge(JdbcTemplate db, ObjectMapper json, OrgFacade org, ImFacade im) {
    this.db = db;
    this.json = json;
    this.org = org;
    this.im = im;
  }

  private record Binding(String team, String conversation, String user, JsonNode agents) {}

  @Transactional
  public void receive(String app, String tenant, JsonNode event) {
    var sender = event.path("sender");
    var message = event.path("message");
    if (!"user".equals(sender.path("sender_type").asString(""))
        || !"group".equals(message.path("chat_type").asString(""))
        || !"text".equals(message.path("message_type").asString(""))) return;
    String openId = sender.path("sender_id").path("open_id").asString("");
    String chat = message.path("chat_id").asString("");
    String external = message.path("message_id").asString("");
    if (tenant.isBlank()
        || openId.isBlank()
        || chat.isBlank()
        || external.isBlank()
        || external.length() > 128) return;
    var binding =
        db
            .query(
                """
        select team_id,conversation_id,users->>cast(? as text),agents::text from int_feishu_binding
        where app_id=? and tenant_key=? and chat_id=? and is_delete=0 for share
        """,
                (r, i) ->
                    new Binding(
                        r.getString(1),
                        r.getString(2),
                        r.getString(3),
                        json.readTree(r.getString(4))),
                openId,
                app,
                tenant,
                chat)
            .stream()
            .findFirst()
            .orElse(null);
    if (binding == null || binding.user() == null || binding.user().isBlank()) return;
    if (org.findTeamById(binding.team()).filter(t -> "ACTIVE".equals(t.status())).isEmpty()
        || im.visibleConversation(binding.conversation(), binding.user())
            .filter(c -> binding.team().equals(c.teamId()))
            .isEmpty()) return;
    var member =
        org.findHumanMember(binding.team(), binding.user())
            .filter(m -> "ACTIVE".equals(m.status()))
            .orElse(null);
    if (member == null) return;
    String content = message.path("content").asString("");
    if (content.isBlank()) return;
    String text = json.readTree(content).path("text").asString("");
    if (text.isBlank()) return;
    Set<String> targets = new LinkedHashSet<>();
    var labels = new java.util.HashMap<String, String>();
    for (var mention : message.path("mentions")) {
      String tag = mention.path("key").asString("");
      String id = mention.path("id").path("open_id").asString("");
      String target = binding.agents().path(id).asString("");
      if (!TAG.matcher(tag).matches() || id.isBlank() || target.isBlank()) return;
      var agent =
          org.findMemberById(binding.team(), target)
              .filter(m -> "AGENT".equals(m.memberType()) && "ACTIVE".equals(m.status()))
              .orElse(null);
      if (agent == null || labels.putIfAbsent(tag, "@" + agent.displayName()) != null) return;
      targets.add(target);
    }
    var seen = new java.util.HashSet<String>();
    var matcher = TAG.matcher(text);
    while (matcher.find()) seen.add(matcher.group());
    if (!seen.equals(labels.keySet())) return;
    String resolved = matcher.replaceAll(m -> Matcher.quoteReplacement(labels.get(m.group())));
    String receipt = IdGenerator.nextId();
    if (db.update(
            """
       insert into int_feishu_receipt(id,app_id,tenant_key,message_id) values(?,?,?,?)
       on conflict(app_id,tenant_key,message_id) do nothing
       """,
            receipt,
            app,
            tenant,
            external)
        == 0) return;
    im.sendMessage(
        new SendMessageCommand(
            binding.conversation(),
            "feishu-" + receipt,
            member.id(),
            "HUMAN",
            "TEXT",
            "NORMAL",
            Map.of("text", resolved),
            resolved,
            targets.stream().map(t -> new MentionInput("MEMBER", t)).toList(),
            null,
            Map.of(),
            "USER",
            binding.user(),
            0,
            null,
            null,
            null,
            false));
  }
}
