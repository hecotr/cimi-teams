package com.cimi.teams.im.adapter;

import com.cimi.teams.bootstrap.ConditionalOnTeamsRole;
import com.cimi.teams.bootstrap.TeamsRole;
import com.cimi.teams.im.application.MessageActions;
import com.cimi.teams.platform.core.response.ApiResponse;
import com.cimi.teams.platform.security.context.CurrentUserResolver;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@ConditionalOnTeamsRole(TeamsRole.API)
@RequestMapping("/api/v1/conversations/{conversation}")
public class MessageActionsController {
  private final MessageActions actions;
  private final CurrentUserResolver users;

  public MessageActionsController(MessageActions actions, CurrentUserResolver users) {
    this.actions = actions;
    this.users = users;
  }

  public record Edit(int version, String text) {}

  public record Preferences(boolean pinned, boolean muted) {}

  public record Policy(String historyVisibility, boolean adminsOnly, boolean agentInitiation) {}

  @PutMapping("/messages/{id}/text")
  public ApiResponse<Integer> edit(
      @PathVariable("conversation") String c,
      @PathVariable("id") String id,
      @RequestBody Edit body) {
    return ApiResponse.ok(
        actions.edit(c, id, body.version(), body.text(), users.requireCurrentUser().userId()));
  }

  @GetMapping("/messages/{id}/revisions")
  public ApiResponse<List<MessageActions.Revision>> history(
      @PathVariable("conversation") String c, @PathVariable("id") String id) {
    return ApiResponse.ok(actions.history(c, id, users.requireCurrentUser().userId()));
  }

  @PutMapping("/preferences")
  public ApiResponse<Boolean> preferences(
      @PathVariable("conversation") String c, @RequestBody Preferences body) {
    actions.preferences(c, body.pinned(), body.muted(), users.requireCurrentUser().userId());
    return ApiResponse.ok(true);
  }

  @PutMapping("/policy")
  public ApiResponse<Boolean> policy(
      @PathVariable("conversation") String c, @RequestBody Policy body) {
    actions.policy(
        c,
        body.historyVisibility(),
        body.adminsOnly(),
        body.agentInitiation(),
        users.requireCurrentUser().userId());
    return ApiResponse.ok(true);
  }

  @PutMapping("/messages/{id}/marks/{kind}")
  public ApiResponse<Boolean> mark(
      @PathVariable("conversation") String c,
      @PathVariable("id") String id,
      @PathVariable("kind") String kind,
      @RequestParam("enabled") boolean enabled) {
    actions.mark(c, id, kind, enabled, users.requireCurrentUser().userId());
    return ApiResponse.ok(true);
  }

  @GetMapping("/marks")
  public ApiResponse<List<MessageActions.Mark>> marks(@PathVariable("conversation") String c) {
    return ApiResponse.ok(actions.marks(c, users.requireCurrentUser().userId()));
  }
}
