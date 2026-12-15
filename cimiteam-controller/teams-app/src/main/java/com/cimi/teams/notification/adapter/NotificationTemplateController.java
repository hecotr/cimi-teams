package com.cimi.teams.notification.adapter;

import com.cimi.teams.bootstrap.ConditionalOnTeamsRole;
import com.cimi.teams.bootstrap.TeamsRole;
import com.cimi.teams.notification.application.NotificationTemplates;
import com.cimi.teams.notification.application.NotificationTemplates.Change;
import com.cimi.teams.notification.application.NotificationTemplates.Template;
import com.cimi.teams.platform.core.response.ApiResponse;
import com.cimi.teams.platform.security.context.CurrentUserResolver;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/admin/notification-templates")
@ConditionalOnTeamsRole(TeamsRole.API)
public class NotificationTemplateController {
  private final NotificationTemplates templates;
  private final CurrentUserResolver users;

  public NotificationTemplateController(
      NotificationTemplates templates, CurrentUserResolver users) {
    this.templates = templates;
    this.users = users;
  }

  @GetMapping
  public ApiResponse<List<Template>> list() {
    return ApiResponse.ok(templates.list(users.requireCurrentUser()));
  }

  @PutMapping("/{category}/{type}")
  public ApiResponse<Template> save(
      @PathVariable("category") String category,
      @PathVariable("type") String type,
      @RequestBody Change change) {
    return ApiResponse.ok(templates.save(users.requireCurrentUser(), category, type, change));
  }
}
