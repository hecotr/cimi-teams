package com.cimi.teams.workbench.adapter;

import com.cimi.teams.bootstrap.ConditionalOnTeamsRole;
import com.cimi.teams.bootstrap.TeamsRole;
import com.cimi.teams.platform.core.error.BizException;
import com.cimi.teams.platform.core.error.CommonErrorCode;
import com.cimi.teams.platform.core.response.ApiResponse;
import com.cimi.teams.platform.security.context.CurrentUserResolver;
import com.cimi.teams.workbench.application.WorkbenchViews;
import com.cimi.teams.workbench.application.WorkbenchViews.Section;
import com.cimi.teams.workbench.application.WorkbenchViews.View;
import java.util.Map;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@ConditionalOnTeamsRole(TeamsRole.API)
@RequestMapping("/api/v1/me/workbench/views")
public class WorkbenchViewController {
  private final CurrentUserResolver users;
  private final WorkbenchViews views;

  public WorkbenchViewController(CurrentUserResolver users, WorkbenchViews views) {
    this.users = users;
    this.views = views;
  }

  private String user() {
    var principal = users.requireCurrentUser();
    if (!principal.isHuman()) throw new BizException(CommonErrorCode.COMMON_4030);
    return principal.userId();
  }

  @GetMapping
  public ApiResponse<Map<Section, View>> read(@RequestParam(defaultValue = "") String projectId) {
    return ApiResponse.ok(views.read(user(), projectId));
  }

  @PutMapping
  public ApiResponse<Map<Section, Integer>> save(
      @RequestParam(defaultValue = "") String projectId, @RequestBody Map<Section, View> changes) {
    return ApiResponse.ok(views.save(user(), projectId, changes));
  }
}
