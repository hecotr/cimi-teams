package com.cimi.teams.definition.adapter;

import com.cimi.teams.bootstrap.ConditionalOnTeamsRole;
import com.cimi.teams.bootstrap.TeamsRole;
import com.cimi.teams.definition.application.TeamDesigns;
import com.cimi.teams.definition.application.TeamTemplates;
import com.cimi.teams.org.api.TeamSummaryDto;
import com.cimi.teams.platform.core.error.BizException;
import com.cimi.teams.platform.core.error.CommonErrorCode;
import com.cimi.teams.platform.core.response.ApiResponse;
import com.cimi.teams.platform.security.context.CurrentUserResolver;
import java.util.List;
import org.springframework.web.bind.annotation.*;

@RestController
@ConditionalOnTeamsRole(TeamsRole.API)
@RequestMapping("/api/v1")
public class TeamTemplateController {
  private final TeamTemplates templates;
  private final TeamDesigns designs;
  private final CurrentUserResolver users;

  public TeamTemplateController(
      TeamTemplates templates, CurrentUserResolver users, TeamDesigns designs) {
    this.designs = designs;
    this.templates = templates;
    this.users = users;
  }

  private String actor() {
    var user = users.requireCurrentUser();
    if (!user.isHuman()) throw new BizException(CommonErrorCode.COMMON_4030);
    return user.userId();
  }

  @GetMapping("/teams/{teamId}/copy-draft")
  public ApiResponse<TeamTemplates.Draft> copy(@PathVariable("teamId") String team) {
    return ApiResponse.ok(templates.copy(team, actor()));
  }

  @PostMapping("/team-templates")
  public ApiResponse<TeamTemplates.Revision> save(@RequestBody TeamTemplates.Save input) {
    return ApiResponse.ok(templates.save(null, input, actor()));
  }

  @PutMapping("/team-templates/{id}")
  public ApiResponse<TeamTemplates.Revision> edit(
      @PathVariable("id") String id, @RequestBody TeamTemplates.Save input) {
    return ApiResponse.ok(templates.save(id, input, actor()));
  }

  @GetMapping("/projects/{project}/team-templates")
  public ApiResponse<List<TeamTemplates.Revision>> list(@PathVariable("project") String project) {
    return ApiResponse.ok(templates.list(project, actor()));
  }

  @GetMapping("/projects/{project}/team-templates/{id}/versions")
  public ApiResponse<List<TeamTemplates.Revision>> history(
      @PathVariable("project") String project, @PathVariable("id") String id) {
    return ApiResponse.ok(templates.history(project, id, actor()));
  }

  @DeleteMapping("/projects/{project}/team-templates/{id}")
  public ApiResponse<Void> remove(
      @PathVariable("project") String project,
      @PathVariable("id") String id,
      @RequestParam("version") int version) {
    templates.remove(project, id, version, actor());
    return ApiResponse.ok(null);
  }

  @PostMapping("/projects/{project}/team-templates/{id}/teams")
  public ApiResponse<TeamSummaryDto> create(
      @PathVariable("project") String project,
      @PathVariable("id") String id,
      @RequestBody TeamTemplates.Instantiate input) {
    return ApiResponse.ok(templates.instantiate(project, id, input, actor()));
  }

  @PostMapping("/projects/{project}/team-designs:generate")
  public ApiResponse<TeamDesigns.Design> generate(
      @PathVariable("project") String project, @RequestBody TeamDesigns.Request input) {
    return ApiResponse.ok(designs.generate(project, input, actor()));
  }

  @PostMapping("/projects/{project}/team-designs:confirm")
  public ApiResponse<TeamSummaryDto> confirm(
      @PathVariable("project") String project, @RequestBody TeamDesigns.Confirm input) {
    return ApiResponse.ok(designs.confirm(project, input, actor()));
  }
}
