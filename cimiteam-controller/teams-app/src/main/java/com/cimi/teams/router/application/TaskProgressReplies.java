package com.cimi.teams.router.application;

import com.cimi.teams.im.api.ImFacade;
import com.cimi.teams.org.api.OrgFacade;
import com.cimi.teams.router.api.RouteDecidedEvent;
import com.cimi.teams.router.domain.RouteRuleCode;
import com.cimi.teams.session.api.SessionFacade;
import com.cimi.teams.task.api.TaskDto;
import com.cimi.teams.task.api.TaskFacade;
import com.cimi.teams.workspace.api.ArtifactIndex;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

@Component
class TaskProgressReplies {
  private final TaskFacade tasks;
  private final ImFacade im;

  private final OrgFacade org;
  private final SessionFacade sessions;
  private final ArtifactIndex artifacts;
  private static final Set<String> RULES =
      Set.of(
          RouteRuleCode.FAST_PROGRESS.name(),
          RouteRuleCode.FAST_ARTIFACTS.name(),
          RouteRuleCode.FAST_MEMBERS.name(),
          RouteRuleCode.FAST_SUMMARY.name());

  TaskProgressReplies(
      TaskFacade tasks,
      ImFacade im,
      OrgFacade org,
      SessionFacade sessions,
      ArtifactIndex artifacts) {
    this.org = org;
    this.sessions = sessions;
    this.artifacts = artifacts;
    this.tasks = tasks;
    this.im = im;
  }

  // 原消息已完成推送，回复和路由记录仍与原消息一起提交。
  @TransactionalEventListener(phase = TransactionPhase.BEFORE_COMMIT)
  public void answer(RouteDecidedEvent event) {
    if (!RULES.contains(event.ruleCode()) || event.taskId() == null) return;
    String answer =
        tasks
            .findTaskById(event.taskId())
            .filter(
                task ->
                    event.teamId().equals(task.teamId())
                        && event.conversationId().equals(task.conversationId()))
            .map(task -> reply(task, event))
            .orElse("当前会话暂无可查询的任务进度。");
    im.replyFast(event.conversationId(), event.messageId(), answer);
  }

  private String reply(TaskDto task, RouteDecidedEvent event) {
    return switch (RouteRuleCode.valueOf(event.ruleCode())) {
      case FAST_MEMBERS -> members(task, event.teamSessionId());
      case FAST_ARTIFACTS -> locations(task);
      case FAST_SUMMARY -> describe(task) + members(task, event.teamSessionId()) + locations(task);
      default -> describe(task);
    };
  }

  private String members(TaskDto task, String session) {
    if (task.assigneeMemberId() == null) return "当前任务尚未指派执行人。";
    return org.findMemberById(task.teamId(), task.assigneeMemberId())
        .filter(m -> "ACTIVE".equals(m.status()))
        .map(
            m -> {
              String state =
                  "AGENT".equals(m.memberType())
                      ? sessions
                          .findMemberSessionByTeamAndMember(session, m.id())
                          .map(s -> "ACTIVE".equals(s.status()) ? "会话已启用" : "会话已暂停")
                          .orElse("暂无活跃会话")
                      : "在组";
              return "执行人：" + m.displayName() + "（" + state + "）。";
            })
        .orElse("原执行人当前不可用。");
  }

  private String locations(TaskDto task) {
    var items = artifacts.find(task.teamId(), List.of(task.id()), task.id(), "", 4);
    if (items.isEmpty()) return "当前任务暂无已发布产物。";
    return "任务详情 → 产物："
        + items.stream()
            .limit(3)
            .map(a -> a.name() + " v" + a.version())
            .collect(Collectors.joining("、"))
        + (items.size() > 3 ? "等。" : "。");
  }

  private static String describe(TaskDto task) {
    String status =
        task.paused()
            ? "已暂停"
            : switch (task.status()) {
              case "BACKLOG" -> "待规划";
              case "READY" -> "已就绪";
              case "IN_PROGRESS" -> "进行中";
              case "IN_REVIEW" -> "待验收";
              case "BLOCKED" -> "已阻塞";
              case "PAUSED" -> "已暂停";
              case "COMPLETED" -> "已完成";
              case "CANCELLED" -> "已取消";
              case "ARCHIVED" -> "已归档";
              default -> "状态待确认";
            };
    return "当前任务" + status + "，第" + task.currentRound() + "轮。";
  }
}
