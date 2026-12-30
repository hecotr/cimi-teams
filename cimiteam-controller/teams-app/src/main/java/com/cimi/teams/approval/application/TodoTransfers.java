package com.cimi.teams.approval.application;

import com.cimi.teams.approval.infrastructure.HumanTodoMapper;
import com.cimi.teams.audit.api.AuditFacade;
import com.cimi.teams.audit.api.RecordAuditCommand;
import com.cimi.teams.notification.api.NotificationFacade;
import com.cimi.teams.notification.api.SendNotificationCommand;
import com.cimi.teams.org.api.OrgFacade;
import com.cimi.teams.platform.core.error.BizException;
import com.cimi.teams.platform.core.error.CommonErrorCode;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class TodoTransfers {
  private final HumanTodoMapper todos;
  private final OrgFacade org;
  private final NotificationFacade notifications;
  private final AuditFacade audit;

  public TodoTransfers(
      HumanTodoMapper todos, OrgFacade org, NotificationFacade notifications, AuditFacade audit) {
    this.todos = todos;
    this.org = org;
    this.notifications = notifications;
    this.audit = audit;
  }

  private boolean eligible(String team, String user) {
    return org.findHumanMember(team, user)
        .filter(m -> "ACTIVE".equals(m.status()) && !"OBSERVER".equals(m.teamRole()))
        .isPresent();
  }

  @Transactional(rollbackFor = Exception.class)
  public void transfer(String id, String actor, String target, Integer version, String reason) {
    if (target == null
        || target.isBlank()
        || target.equals(actor)
        || version == null
        || reason == null
        || reason.isBlank()
        || reason.length() > 500)
      throw new BizException(CommonErrorCode.COMMON_4000, "需指定其他处理人、版本及转交原因（最多500字）");
    var todo = todos.selectById(id);
    if (todo == null) throw new BizException(CommonErrorCode.COMMON_4040, "待办不存在");
    String team = todo.getTeamId();
    if (!actor.equals(todo.getAssigneeUserId())
        || !"TASK".equals(todo.getTargetType())
        || !"GENERAL_APPROVAL".equals(todo.getKind())
        || todo.getActivationId() != null
        || !eligible(team, actor)
        || !eligible(team, target))
      throw new BizException(CommonErrorCode.COMMON_4030, "仅当前处理人可向同团队有效处理人转交普通任务审批");
    org.requireActiveTeam(team);
    if (todos.transfer(id, actor, target, version) != 1)
      throw new BizException(CommonErrorCode.COMMON_4090, "待办已变更或结束");
    audit.record(
        new RecordAuditCommand(
            actor,
            "USER",
            null,
            "todo.transfer",
            "TODO",
            id,
            team,
            "to=" + target + ", reason=" + reason.strip(),
            null,
            "WEB",
            null,
            "SUCCESS"));
    notifications.sendNotification(
        new SendNotificationCommand(
            target,
            "TODO",
            "TODO_TRANSFERRED",
            "HIGH",
            todo.getTitle(),
            reason.strip(),
            "TODO",
            id,
            "/todos/" + id));
  }
}
