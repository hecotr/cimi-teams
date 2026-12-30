package com.cimi.teams.query.adapter;

import com.cimi.teams.bootstrap.ConditionalOnTeamsRole;
import com.cimi.teams.bootstrap.TeamsRole;
import com.cimi.teams.platform.core.response.ApiResponse;
import com.cimi.teams.platform.security.context.CurrentUserResolver;
import com.cimi.teams.query.application.RecentVisits;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@ConditionalOnTeamsRole(TeamsRole.API)
@RequestMapping("/api/v1/me/workbench/recent")
public class RecentVisitController {
  private final RecentVisits visits;
  private final CurrentUserResolver users;

  public RecentVisitController(RecentVisits visits, CurrentUserResolver users) {
    this.visits = visits;
    this.users = users;
  }

  @PostMapping("/{kind}/{id}")
  public ApiResponse<Void> record(
      @PathVariable("kind") RecentVisits.Kind kind, @PathVariable("id") String id) {
    visits.record(users.requireCurrentUser().userId(), kind, id);
    return ApiResponse.ok(null);
  }

  @GetMapping
  public ApiResponse<List<RecentVisits.Visit>> list() {
    return ApiResponse.ok(visits.list(users.requireCurrentUser().userId()));
  }
}
