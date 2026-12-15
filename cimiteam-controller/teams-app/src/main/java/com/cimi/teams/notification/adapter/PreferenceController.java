package com.cimi.teams.notification.adapter;

import com.cimi.teams.bootstrap.ConditionalOnTeamsRole;
import com.cimi.teams.bootstrap.TeamsRole;
import com.cimi.teams.notification.application.NotificationPreferences;
import com.cimi.teams.notification.application.NotificationPreferences.Versioned;
import com.cimi.teams.platform.core.error.BizException;
import com.cimi.teams.platform.core.error.CommonErrorCode;
import com.cimi.teams.platform.core.response.ApiResponse;
import com.cimi.teams.platform.security.context.CurrentUserResolver;
import org.springframework.web.bind.annotation.*;

@RestController
@ConditionalOnTeamsRole(TeamsRole.API)
@RequestMapping("/api/v1/me/settings")
public class PreferenceController {
  private final CurrentUserResolver users;
  private final NotificationPreferences preferences;

  public PreferenceController(CurrentUserResolver users, NotificationPreferences preferences) {
    this.users = users;
    this.preferences = preferences;
  }

  private String user() {
    var principal = users.requireCurrentUser();
    if (!principal.isHuman()) throw new BizException(CommonErrorCode.COMMON_4030);
    return principal.userId();
  }

  @GetMapping
  public ApiResponse<Versioned> read() {
    return ApiResponse.ok(preferences.read(user()));
  }

  @PutMapping
  public ApiResponse<Versioned> save(@RequestBody Versioned value) {
    return ApiResponse.ok(preferences.save(user(), value));
  }
}
