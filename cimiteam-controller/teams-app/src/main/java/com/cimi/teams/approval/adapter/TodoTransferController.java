package com.cimi.teams.approval.adapter;

import com.cimi.teams.approval.application.TodoTransfers;
import com.cimi.teams.bootstrap.ConditionalOnTeamsRole;
import com.cimi.teams.bootstrap.TeamsRole;
import com.cimi.teams.platform.core.response.ApiResponse;
import com.cimi.teams.platform.security.context.CurrentUserResolver;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
@ConditionalOnTeamsRole(TeamsRole.API)
public class TodoTransferController {
  private final TodoTransfers transfers;
  private final CurrentUserResolver users;

  public TodoTransferController(TodoTransfers transfers, CurrentUserResolver users) {
    this.transfers = transfers;
    this.users = users;
  }

  public record Transfer(String assigneeUserId, Integer version, String reason) {}

  @PostMapping("/api/v1/todos/{id}:transfer")
  public ApiResponse<Void> transfer(@PathVariable("id") String id, @RequestBody Transfer input) {
    transfers.transfer(
        id,
        users.requireCurrentUser().userId(),
        input.assigneeUserId(),
        input.version(),
        input.reason());
    return ApiResponse.ok(null);
  }
}
