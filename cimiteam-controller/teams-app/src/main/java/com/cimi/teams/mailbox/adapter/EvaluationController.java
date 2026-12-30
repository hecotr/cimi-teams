package com.cimi.teams.mailbox.adapter;

import com.cimi.teams.bootstrap.ConditionalOnTeamsRole;
import com.cimi.teams.bootstrap.TeamsRole;
import com.cimi.teams.mailbox.application.Evaluations;
import com.cimi.teams.platform.core.error.BizException;
import com.cimi.teams.platform.core.error.CommonErrorCode;
import com.cimi.teams.platform.core.response.ApiResponse;
import com.cimi.teams.platform.security.context.CurrentUserResolver;
import org.springframework.web.bind.annotation.*;

@RestController
@ConditionalOnTeamsRole(TeamsRole.API)
@RequestMapping("/api/v1/teams/{team}/evaluations")
public class EvaluationController {
  private final CurrentUserResolver users;
  private final Evaluations service;

  public EvaluationController(CurrentUserResolver users, Evaluations service) {
    this.users = users;
    this.service = service;
  }

  private String actor() {
    var user = users.requireCurrentUser();
    if (!user.isHuman()) throw new BizException(CommonErrorCode.COMMON_4030);
    return user.userId();
  }

  @GetMapping
  public ApiResponse<Evaluations.Board> list(@PathVariable("team") String team) {
    return ApiResponse.ok(service.list(team, actor()));
  }

  @GetMapping("/{id}")
  public ApiResponse<Evaluations.Detail> detail(
      @PathVariable("team") String team, @PathVariable("id") String id) {
    return ApiResponse.ok(service.detail(team, id, actor()));
  }

  @PostMapping
  public ApiResponse<Evaluations.Detail> create(
      @PathVariable("team") String team,
      @RequestHeader("Idempotency-Key") String key,
      @RequestBody Evaluations.Definition input) {
    return ApiResponse.ok(service.create(team, key, input, actor()));
  }

  @PostMapping("/{id}/actions")
  public ApiResponse<Evaluations.Detail> action(
      @PathVariable("team") String team,
      @PathVariable("id") String id,
      @RequestBody Evaluations.Change input) {
    return ApiResponse.ok(service.change(team, id, input, actor()));
  }
}
