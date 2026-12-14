package com.cimi.teams.ops.adapter;

import com.cimi.teams.bootstrap.ConditionalOnTeamsRole;
import com.cimi.teams.bootstrap.TeamsRole;
import com.cimi.teams.ops.application.PilotSamples;
import com.cimi.teams.ops.domain.PilotMetrics;
import com.cimi.teams.platform.core.error.BizException;
import com.cimi.teams.platform.core.error.CommonErrorCode;
import com.cimi.teams.platform.core.response.ApiResponse;
import com.cimi.teams.platform.security.context.CurrentUserResolver;
import com.cimi.teams.platform.security.principal.TeamsPrincipal;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
@ConditionalOnTeamsRole(TeamsRole.API)
public class PilotController {
  private final PilotSamples samples;
  private final CurrentUserResolver users;

  public PilotController(PilotSamples samples, CurrentUserResolver users) {
    this.samples = samples;
    this.users = users;
  }

  private String admin() {
    var user = users.requireCurrentUser();
    if (!user.hasRole(TeamsPrincipal.ROLE_SUPER_ADMIN))
      throw new BizException(CommonErrorCode.COMMON_4030);
    return user.userId();
  }

  @PutMapping("/api/v1/ops/pilot/samples")
  public ApiResponse<Integer> save(@RequestBody PilotMetrics.Sample sample) {
    return ApiResponse.ok(samples.save(sample, admin()));
  }

  @GetMapping("/api/v1/ops/pilot/export")
  public ResponseEntity<PilotMetrics.Report> export() {
    admin();
    return ResponseEntity.ok()
        .header("Content-Disposition", "attachment; filename=pilot.json")
        .header("Cache-Control", "no-store")
        .body(samples.report());
  }
}
