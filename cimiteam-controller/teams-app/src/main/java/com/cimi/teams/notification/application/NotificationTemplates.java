package com.cimi.teams.notification.application;

import com.cimi.teams.audit.api.AuditFacade;
import com.cimi.teams.audit.api.RecordAuditCommand;
import com.cimi.teams.notification.domain.NotificationCategory;
import com.cimi.teams.notification.domain.NotificationText;
import com.cimi.teams.notification.domain.NotificationUnreadPolicy;
import com.cimi.teams.platform.core.error.BizException;
import com.cimi.teams.platform.core.error.CommonErrorCode;
import com.cimi.teams.platform.core.id.IdGenerator;
import com.cimi.teams.platform.security.principal.TeamsPrincipal;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.DataClassRowMapper;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class NotificationTemplates {
  private final JdbcTemplate db;
  private final AuditFacade audit;

  public NotificationTemplates(JdbcTemplate db, AuditFacade audit) {
    this.db = db;
    this.audit = audit;
  }

  public record Template(
      String id,
      String category,
      String type,
      String title,
      String body,
      boolean enabled,
      long version) {}

  public record Change(
      String title, String body, Boolean enabled, Long expectedVersion, String reason) {}

  private static final String FIELDS = "id, category, type, title, body, enabled, version";
  private static final DataClassRowMapper<Template> ROW = new DataClassRowMapper<>(Template.class);

  Optional<NotificationText> active(String category, String type) {
    return db
        .query(
            "select title, body from nt_template where category=? and type=? and enabled and is_delete=0",
            (rs, i) -> new NotificationText(rs.getString(1), rs.getString(2)),
            category,
            type)
        .stream()
        .findFirst();
  }

  public List<Template> list(TeamsPrincipal actor) {
    requireAdmin(actor);
    return db.query(
        "select " + FIELDS + " from nt_template where is_delete=0 order by category,type", ROW);
  }

  @Transactional
  public Template save(TeamsPrincipal actor, String rawCategory, String rawType, Change change) {
    requireAdmin(actor);
    String category = NotificationCategory.parse(rawCategory).name();
    String type = NotificationUnreadPolicy.validateType(rawType);
    if (change == null
        || change.enabled() == null
        || change.expectedVersion() == null
        || change.expectedVersion() < 0
        || change.reason() == null
        || change.reason().isBlank()
        || change.reason().length() > 256)
      throw new BizException(CommonErrorCode.COMMON_4000, "请提供启用状态、非负版本号和 256 字以内的修改原因");
    var text = NotificationText.template(change.title(), change.body());
    String user = actor.userId();
    List<Template> rows =
        change.expectedVersion() == 0
            ? db.query(
                """
        insert into nt_template(id,category,type,title,body,enabled,create_by,update_by)
        values(?,?,?,?,?,?,?,?) on conflict(category,type) do nothing returning
        """
                    + FIELDS,
                ROW,
                IdGenerator.nextId(),
                category,
                type,
                text.title(),
                text.body(),
                change.enabled(),
                user,
                user)
            : db.query(
                """
        update nt_template set title=?,body=?,enabled=?,version=version+1,update_by=?,update_time=now()
        where category=? and type=? and version=? and is_delete=0 returning
        """
                    + FIELDS,
                ROW,
                text.title(),
                text.body(),
                change.enabled(),
                user,
                category,
                type,
                change.expectedVersion());
    if (rows.isEmpty()) throw new BizException(CommonErrorCode.COMMON_4090, "通知模板版本冲突，请刷新");
    var saved = rows.get(0);
    audit.record(
        new RecordAuditCommand(
            user,
            "USER",
            null,
            "notification.template.update",
            "NOTIFICATION_TEMPLATE",
            saved.id(),
            null,
            "version="
                + saved.version()
                + ", enabled="
                + saved.enabled()
                + ", "
                + change.reason().trim(),
            null,
            "WEB",
            null,
            "SUCCESS"));
    return saved;
  }

  private static void requireAdmin(TeamsPrincipal actor) {
    if (actor == null || !actor.hasRole(TeamsPrincipal.ROLE_SUPER_ADMIN))
      throw new BizException(CommonErrorCode.COMMON_4030);
  }
}
