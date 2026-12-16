package com.cimi.teams.grant.adapter;

import com.cimi.teams.bootstrap.ConditionalOnTeamsRole;
import com.cimi.teams.bootstrap.TeamsRole;
import com.cimi.teams.grant.application.Delegations;
import com.cimi.teams.platform.core.response.ApiResponse;
import com.cimi.teams.platform.security.context.CurrentUserResolver;
import java.time.Instant;
import java.util.List;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@ConditionalOnTeamsRole(TeamsRole.API)
@RequestMapping("/api/v1/me/delegations")
public class DelegationController {
  private final Delegations service;
  private final CurrentUserResolver users;

  public DelegationController(Delegations service, CurrentUserResolver users) {
    this.service = service;
    this.users = users;
  }

  public record Request(
      String taskId, String memberId, String connector, String operation, Instant expiresAt) {}

  @GetMapping
  public ApiResponse<List<Delegations.Delegation>> list() {
    return ApiResponse.ok(service.list(users.requireCurrentUser().userId()));
  }

  @PostMapping
  public ApiResponse<String> delegate(@RequestBody Request input) {
    return ApiResponse.ok(
        service.delegate(
            input.taskId(),
            input.memberId(),
            input.connector(),
            input.operation(),
            input.expiresAt(),
            users.requireCurrentUser().userId()));
  }

  public record Renewal(Integer version, Instant expiresAt) {}

  @PostMapping("/{id}/renew")
  public ApiResponse<Boolean> renew(@PathVariable("id") String id, @RequestBody Renewal input) {
    service.renew(id, input.version(), input.expiresAt(), users.requireCurrentUser().userId());
    return ApiResponse.ok(true);
  }

  @DeleteMapping("/{id}")
  public ApiResponse<Boolean> revoke(@PathVariable("id") String id) {
    service.revoke(id, users.requireCurrentUser().userId());
    return ApiResponse.ok(true);
  }
}
