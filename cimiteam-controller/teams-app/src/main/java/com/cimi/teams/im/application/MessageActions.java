package com.cimi.teams.im.application;

import com.cimi.teams.im.domain.ImDomainRules;
import com.cimi.teams.im.infrastructure.WsSessionPushPort;
import com.cimi.teams.platform.core.error.BizException;
import com.cimi.teams.platform.core.error.CommonErrorCode;
import com.cimi.teams.platform.core.id.IdGenerator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

@Service
public class MessageActions {
  private final com.cimi.teams.org.api.OrgFacade org;
  private final JdbcTemplate db;
  private final ImMessageService messages;
  private final ObjectProvider<WsSessionPushPort> push;

  public MessageActions(
      com.cimi.teams.org.api.OrgFacade org,
      JdbcTemplate db,
      ImMessageService messages,
      ObjectProvider<WsSessionPushPort> push) {
    this.org = org;
    this.db = db;
    this.messages = messages;
    this.push = push;
  }

  public record Revision(int revision, String text) {}

  public record Mark(String messageId, String kind) {}

  private static BizException denied() {
    return new BizException(CommonErrorCode.COMMON_4030, "当前成员不可执行该操作");
  }

  private String member(String conversation, String actor) {
    var members =
        db.queryForList(
            "select team_member_id from im_conversation_member where conversation_id=? and user_id=? and status='ACTIVE' and is_delete=0",
            String.class,
            conversation,
            actor);
    if (members.isEmpty()) throw denied();
    return members.get(0);
  }

  @Transactional(rollbackFor = Exception.class)
  public int edit(String conversation, String id, int expected, String text, String actor) {
    ImDomainRules.validateTextContent(text);
    var original = messages.getMessage(conversation, id, actor);
    if (!member(conversation, actor).equals(original.senderMemberId())
        || !"HUMAN".equals(original.senderType())
        || !"TEXT".equals(original.type())) throw denied();
    var changed =
        db.queryForList(
"""
select m.id from im_message m join im_conversation c on c.id=m.conversation_id
where m.id=? and m.edit_version=? and m.status='NORMAL' and c.status='ACTIVE' and m.is_delete=0 and c.is_delete=0 for update of m,c
""",
            String.class,
            id,
            expected);
    if (changed.isEmpty()) throw new BizException(CommonErrorCode.COMMON_4090, "消息已修改、撤回或会话已归档");
    db.update(
"""
insert into im_message_revision(id,message_id,revision,content,content_text,create_by,update_by)
select ?,id,edit_version,content,content_text,?,? from im_message where id=?
""",
        IdGenerator.nextId(),
        actor,
        actor,
        id);
    db.update(
"""
update im_message set edit_version=edit_version+1,content=jsonb_set(content,'{text}',to_jsonb(cast(? as text))),content_text=?,update_by=?,update_time=now() where id=?
""",
        text,
        text,
        actor,
        id);
    db.update(
        "update im_conversation set last_message_preview=?,version=version+1,update_by=?,update_time=now() where id=? and last_message_id=?",
        ImDomainRules.buildPreview(text),
        actor,
        conversation,
        id);
    TransactionSynchronizationManager.registerSynchronization(
        new TransactionSynchronization() {
          @Override
          public void afterCommit() {
            push.ifAvailable(
                p ->
                    p.broadcastToConversation(
                        conversation,
                        "PUSH",
                        Map.of(
                            "event",
                            "EDITED",
                            "messageId",
                            id,
                            "seq",
                            original.seq(),
                            "version",
                            expected + 1)));
          }
        });
    return expected + 1;
  }

  public List<Revision> history(String conversation, String id, String actor) {
    var msg = messages.getMessage(conversation, id, actor);
    if (!"NORMAL".equals(msg.status()) || !member(conversation, actor).equals(msg.senderMemberId()))
      throw denied();
    return db.query(
        "select revision,content_text from im_message_revision where message_id=? and is_delete=0 order by revision",
        (rs, n) -> new Revision(rs.getInt(1), rs.getString(2)),
        id);
  }

  public void preferences(String conversation, boolean pinned, boolean muted, String actor) {
    if (db.update(
            "update im_conversation_member set pinned=?,muted=?,update_by=?,update_time=now() where conversation_id=? and user_id=? and status='ACTIVE' and is_delete=0",
            pinned,
            muted,
            actor,
            conversation,
            actor)
        != 1) throw denied();
  }

  @Transactional(rollbackFor = Exception.class)
  public void mark(String conversation, String id, String kind, boolean enabled, String actor) {
    if (!Set.of("FAVORITE", "DECISION", "IMPORTANT").contains(kind))
      throw new BizException(CommonErrorCode.COMMON_4000, "未知标记");
    var msg = messages.getMessage(conversation, id, actor);
    if (!"NORMAL".equals(msg.status())) throw denied();
    String owner = "FAVORITE".equals(kind) ? actor : "";
    if (!enabled) {
      db.update(
          "update im_message_mark set is_delete=1,update_time=now(),update_by=? where message_id=? and kind=? and owner_id=? and create_by=?",
          actor,
          id,
          kind,
          owner,
          actor);
      return;
    }
    db.update(
"""
insert into im_message_mark(id,message_id,kind,owner_id,create_by,update_by) values(?,?,?,?,?,?)
on conflict(message_id,kind,owner_id) do update set is_delete=0,create_by=excluded.create_by,update_by=excluded.update_by,update_time=now() where im_message_mark.is_delete=1
""",
        IdGenerator.nextId(),
        id,
        kind,
        owner,
        actor,
        actor);
  }

  public List<Mark> marks(String conversation, String actor) {
    member(conversation, actor);
    return db.query(
"""
select k.message_id,k.kind from im_message_mark k join im_message m on m.id=k.message_id
join im_conversation c on c.id=m.conversation_id join im_conversation_member cm on cm.conversation_id=c.id
where c.id=? and cm.user_id=? and cm.status='ACTIVE' and cm.is_delete=0 and c.is_delete=0 and m.status='NORMAL'
and (c.history_visibility='ALL' or m.seq>=cm.joined_seq) and m.is_delete=0 and k.is_delete=0 and k.owner_id in ('',?) order by m.seq desc,k.kind
""",
        (rs, n) -> new Mark(rs.getString(1), rs.getString(2)),
        conversation,
        actor,
        actor);
  }

  @Transactional(rollbackFor = Exception.class)
  public void policy(
      String conversation,
      String history,
      boolean adminsOnly,
      boolean agentInitiation,
      String actor) {
    String memberId = member(conversation, actor);
    String team =
        db.queryForObject(
            "select team_id from im_conversation where id=? and is_delete=0 for update",
            String.class,
            conversation);
    if (org.findMemberById(team, memberId)
        .filter(
            m ->
                "ACTIVE".equals(m.status())
                    && ("OWNER".equals(m.teamRole()) || "ADMIN".equals(m.teamRole())))
        .isEmpty()) throw denied();
    if (!"ALL".equals(history) && !"SINCE_JOIN".equals(history))
      throw new BizException(CommonErrorCode.COMMON_4000, "未知历史可见性");
    if (db.update(
            "update im_conversation set history_visibility=?,admins_only=?,agent_initiation=?,version=version+1,update_by=?,update_time=now() where id=? and status='ACTIVE'",
            history,
            adminsOnly,
            agentInitiation,
            actor,
            conversation)
        != 1) throw denied();
  }

  public record Decision(String conversationId, String messageId, long seq) {}

  public List<Decision> decisions(String team, String actor) {
    if (!org.isTeamMember(team, actor)) throw denied();
    return db.query(
        """
 select c.id,m.id,m.seq from im_message_mark k join im_message m on m.id=k.message_id
 join im_conversation c on c.id=m.conversation_id join im_conversation_member cm on cm.conversation_id=c.id
 where c.team_id=? and cm.user_id=? and cm.status='ACTIVE' and cm.is_delete=0 and c.is_delete=0 and m.status='NORMAL'
 and (c.history_visibility='ALL' or m.seq>=cm.joined_seq) and m.is_delete=0 and k.is_delete=0 and k.kind='DECISION'
 order by k.update_time desc,k.id limit 200
 """,
        (r, n) -> new Decision(r.getString(1), r.getString(2), r.getLong(3)),
        team,
        actor);
  }
}
