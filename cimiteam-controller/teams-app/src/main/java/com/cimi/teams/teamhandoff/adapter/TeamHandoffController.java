package com.cimi.teams.teamhandoff.adapter;

import com.cimi.teams.bootstrap.ConditionalOnTeamsRole;
import com.cimi.teams.bootstrap.TeamsRole;
import com.cimi.teams.platform.core.response.ApiResponse;
import com.cimi.teams.platform.security.context.CurrentUserResolver;
import com.cimi.teams.teamhandoff.application.TeamHandoffs;
import com.cimi.teams.teamhandoff.application.TeamHandoffs.Card;
import com.cimi.teams.teamhandoff.application.TeamHandoffs.Publish;
import com.cimi.teams.teamhandoff.application.TeamHandoffs.Respond;
import com.cimi.teams.teamhandoff.application.TeamHandoffs.Send;
import com.cimi.teams.teamhandoff.infrastructure.HandoffMapper.Offer;
import com.cimi.teams.teamhandoff.infrastructure.HandoffMapper.Pending;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/teams/{team}")
@ConditionalOnTeamsRole(TeamsRole.API)
public class TeamHandoffController {
  private final CurrentUserResolver users;
  private final TeamHandoffs service;

  public TeamHandoffController(CurrentUserResolver users, TeamHandoffs service) {
    this.users = users;
    this.service = service;
  }

  private String actor() {
    return users.requireCurrentUser().userId();
  }

  @GetMapping("/handoff-services")
  public ApiResponse<List<Offer>> offers(@PathVariable("team") String team) {
    return ApiResponse.ok(service.offers(actor(), team));
  }

  @PutMapping("/handoff-services")
  public ApiResponse<Offer> publish(
      @PathVariable("team") String team, @Valid @RequestBody Publish input) {
    return ApiResponse.ok(service.publish(actor(), team, input));
  }

  public record Pin(@NotNull Boolean pinned) {}

  @PutMapping("/handoff-services/{id}/pin")
  public ApiResponse<Offer> pin(
      @PathVariable("team") String team,
      @PathVariable("id") String id,
      @Valid @RequestBody Pin input) {
    return ApiResponse.ok(service.pin(actor(), team, id, input.pinned()));
  }

  @GetMapping("/handoffs/waiting")
  public ApiResponse<List<Pending>> pending(@PathVariable("team") String team) {
    return ApiResponse.ok(service.pending(actor(), team));
  }

  @GetMapping("/handoffs")
  public ApiResponse<List<Card>> list(
      @PathVariable("team") String team,
      @RequestParam(name = "offset", defaultValue = "0") int offset) {
    return ApiResponse.ok(service.list(actor(), team, offset));
  }

  @GetMapping("/handoffs/{id}")
  public ApiResponse<Card> read(@PathVariable("team") String team, @PathVariable("id") String id) {
    return ApiResponse.ok(service.read(actor(), team, id));
  }

  @PostMapping("/handoffs")
  public ApiResponse<Card> send(@PathVariable("team") String team, @Valid @RequestBody Send input) {
    return ApiResponse.ok(service.send(actor(), team, input));
  }

  @PostMapping("/handoffs/{id}/actions")
  public ApiResponse<Card> respond(
      @PathVariable("team") String team,
      @PathVariable("id") String id,
      @Valid @RequestBody Respond input) {
    return ApiResponse.ok(service.respond(actor(), team, id, input));
  }
}
