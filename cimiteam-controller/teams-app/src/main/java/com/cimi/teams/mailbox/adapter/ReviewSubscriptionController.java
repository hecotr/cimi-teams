package com.cimi.teams.mailbox.adapter;

import com.cimi.teams.bootstrap.ConditionalOnTeamsRole;
import com.cimi.teams.bootstrap.TeamsRole;
import com.cimi.teams.mailbox.application.ReviewSubscriptions;
import com.cimi.teams.platform.core.response.ApiResponse;
import com.cimi.teams.platform.security.context.CurrentUserResolver;
import java.time.Instant;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@ConditionalOnTeamsRole(TeamsRole.API)
@RequestMapping("/api/v1/tasks/{taskId}")
public class ReviewSubscriptionController {
  private final ReviewSubscriptions subscriptions;
  private final CurrentUserResolver users;

  public ReviewSubscriptionController(
      ReviewSubscriptions subscriptions, CurrentUserResolver users) {
    this.subscriptions = subscriptions;
    this.users = users;
  }

  public record Subscription(Instant expiresAt) {}

  @PutMapping("/review-subscriptions/{memberId}")
  public ApiResponse<Boolean> subscribe(
      @PathVariable("taskId") String id,
      @PathVariable("memberId") String member,
      @RequestBody Subscription input) {
    subscriptions.subscribe(id, member, input.expiresAt(), users.requireCurrentUser().userId());
    return ApiResponse.ok(true);
  }

  @DeleteMapping("/review-subscriptions/{memberId}")
  public ApiResponse<Boolean> cancel(
      @PathVariable("taskId") String id, @PathVariable("memberId") String member) {
    subscriptions.cancel(id, member, users.requireCurrentUser().userId());
    return ApiResponse.ok(true);
  }

  @GetMapping("/review-subscriptions")
  public ApiResponse<java.util.List<ReviewSubscriptions.Subscription>> list(
      @PathVariable("taskId") String id) {
    return ApiResponse.ok(subscriptions.list(id, users.requireCurrentUser().userId()));
  }

  @PutMapping("/review-subscriptions/{memberId}/enabled")
  public ApiResponse<Boolean> enabled(
      @PathVariable("taskId") String id,
      @PathVariable("memberId") String member,
      @RequestParam("enabled") boolean enabled) {
    subscriptions.setEnabled(id, member, enabled, users.requireCurrentUser().userId());
    return ApiResponse.ok(true);
  }

  @PostMapping("/agents/{memberId}/wake")
  public ApiResponse<Boolean> wake(
      @PathVariable("taskId") String id,
      @PathVariable("memberId") String member,
      @RequestHeader("Idempotency-Key") String request) {
    subscriptions.wake(id, member, request, users.requireCurrentUser().userId());
    return ApiResponse.ok(true);
  }
}
