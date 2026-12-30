package com.cimi.teams.org.adapter;

import com.cimi.teams.bootstrap.ConditionalOnTeamsRole;
import com.cimi.teams.bootstrap.TeamsRole;
import com.cimi.teams.org.application.MembershipInvitations;
import com.cimi.teams.org.application.MembershipInvitations.Invitation;
import com.cimi.teams.platform.core.response.ApiResponse;
import com.cimi.teams.platform.security.context.CurrentUserResolver;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import java.util.List;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1")
@ConditionalOnTeamsRole(TeamsRole.API)
public class MembershipInvitationController {
  private final MembershipInvitations invitations;
  private final CurrentUserResolver users;

  public MembershipInvitationController(
      MembershipInvitations invitations, CurrentUserResolver users) {
    this.invitations = invitations;
    this.users = users;
  }

  private String actor() {
    return users.requireCurrentUser().userId();
  }

  @GetMapping("/project-invitations")
  public ApiResponse<List<Invitation>> projects() {
    return ApiResponse.ok(invitations.incoming(actor(), false));
  }

  @GetMapping("/team-invitations")
  public ApiResponse<List<Invitation>> teams() {
    return ApiResponse.ok(invitations.incoming(actor(), true));
  }

  @GetMapping({"/projects/{project}/invitations", "/teams/{team}/invitations"})
  public ApiResponse<List<Invitation>> sent(
      @PathVariable(name = "project", required = false) String project,
      @PathVariable(name = "team", required = false) String team) {
    return ApiResponse.ok(invitations.sent(actor(), project, team));
  }

  public record Request(@NotBlank String userId, @NotBlank String role) {}

  @PostMapping({"/projects/{project}/invitations", "/teams/{team}/invitations"})
  public ApiResponse<Invitation> send(
      @PathVariable(name = "project", required = false) String project,
      @PathVariable(name = "team", required = false) String team,
      @Valid @RequestBody Request request) {
    return ApiResponse.ok(
        invitations.send(actor(), project, team, request.userId(), request.role()));
  }

  @DeleteMapping({"/projects/{project}/invitations/{id}", "/teams/{team}/invitations/{id}"})
  public ApiResponse<Void> revoke(
      @PathVariable(name = "project", required = false) String project,
      @PathVariable(name = "team", required = false) String team,
      @PathVariable("id") String id) {
    invitations.revoke(actor(), project, team, id);
    return ApiResponse.ok();
  }

  @PostMapping({"/project-invitations/{id}:accept", "/team-invitations/{id}:accept"})
  public ApiResponse<Void> accept(@PathVariable("id") String id) {
    invitations.respond(actor(), id, true);
    return ApiResponse.ok();
  }

  @PostMapping({"/project-invitations/{id}:decline", "/team-invitations/{id}:decline"})
  public ApiResponse<Void> decline(@PathVariable("id") String id) {
    invitations.respond(actor(), id, false);
    return ApiResponse.ok();
  }
}
