package com.cimi.teams.task.adapter;

import com.cimi.teams.bootstrap.ConditionalOnTeamsRole;
import com.cimi.teams.bootstrap.TeamsRole;
import com.cimi.teams.platform.core.response.ApiResponse;
import com.cimi.teams.platform.security.context.CurrentUserResolver;
import com.cimi.teams.task.api.Handoff;
import com.cimi.teams.task.application.Handoffs;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@ConditionalOnTeamsRole(TeamsRole.API)
@RequestMapping("/api/v1/tasks/{taskId}/handoffs")
public class HandoffController {
  private final CurrentUserResolver users;
  private final Handoffs handoffs;

  public HandoffController(CurrentUserResolver users, Handoffs handoffs) {
    this.users = users;
    this.handoffs = handoffs;
  }

  public record Transfer(
      int version,
      String targetMemberId,
      String summary,
      String progress,
      List<String> artifactVersions) {}

  @GetMapping
  public ApiResponse<List<Handoff>> history(@PathVariable("taskId") String id) {
    return ApiResponse.ok(handoffs.history(id, users.requireCurrentUser().userId()));
  }

  @PostMapping
  public ApiResponse<Handoff> transfer(
      @PathVariable("taskId") String id, @RequestBody Transfer input) {
    return ApiResponse.ok(
        handoffs.transfer(
            id,
            input.version(),
            input.targetMemberId(),
            input.summary(),
            input.progress(),
            input.artifactVersions(),
            users.requireCurrentUser().userId()));
  }
}
