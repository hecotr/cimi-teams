package com.cimi.teams.routine.application;

import com.cimi.teams.task.api.TaskFacade;
import com.cimi.teams.task.api.TaskStatusChangedEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** Capture the exact finished version while the task transaction still holds its lock. */
@Component
class RoutineTaskEvents {
  private final TaskFacade tasks;
  private final RoutineStore store;

  RoutineTaskEvents(TaskFacade tasks, RoutineStore store) {
    this.tasks = tasks;
    this.store = store;
  }

  @EventListener
  @Transactional
  public void changed(TaskStatusChangedEvent event) {
    switch (event.toStatus()) {
      case "CANCELLED" -> store.closeTasks(event.taskId(), "已取消");
      case "ARCHIVED" -> store.closeTasks(event.taskId(), "已归档");
      case "COMPLETED" -> {
        store.closeTasks(event.taskId(), "已完成");
        var rules = store.dependencies(event.teamId(), event.taskId());
        if (rules.isEmpty()) return;
        var upstream = tasks.findTaskById(event.taskId()).orElse(null);
        if (upstream == null
            || !"COMPLETED".equals(upstream.status())
            || !event.teamId().equals(upstream.teamId())) return;
        String source = upstream.id() + "@" + upstream.version();
        for (var rule : rules) {
          // Use the same source key as the authenticated event endpoint. The scheduler
          // rechecks the rule, owner, task visibility and version before doing any work.
          store.reserve(rule, "event:" + source, "依赖触发", source, "系统", event.occurredAt(), "");
        }
      }
      default -> {}
    }
  }
}
