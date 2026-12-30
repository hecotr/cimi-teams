package com.cimi.teams.definition.adapter;

import com.cimi.teams.bootstrap.ConditionalOnTeamsRole;
import com.cimi.teams.bootstrap.TeamsRole;
import com.cimi.teams.definition.api.CollabDefinitionDto;
import com.cimi.teams.definition.application.WorkflowDrafts;
import com.cimi.teams.definition.application.WorkflowPublisher;
import com.cimi.teams.platform.core.response.ApiResponse;
import com.cimi.teams.platform.security.context.CurrentUserResolver;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@ConditionalOnTeamsRole(TeamsRole.API)
@RequestMapping("/api/v1/teams/{teamId}/collab-definition/versions")
public class WorkflowController {
  private final WorkflowDrafts drafts;
  private final WorkflowPublisher publisher;
  private final CurrentUserResolver users;

  public WorkflowController(
      WorkflowPublisher publisher, WorkflowDrafts drafts, CurrentUserResolver users) {
    this.drafts = drafts;
    this.publisher = publisher;
    this.users = users;
  }

  @PostMapping
  public ApiResponse<CollabDefinitionDto> publish(
      @PathVariable("teamId") String teamId, @RequestBody WorkflowPublisher.Publish input) {
    return ApiResponse.ok(publisher.publish(teamId, input, users.requireCurrentUser().userId()));
  }

  @GetMapping
  public ApiResponse<java.util.List<WorkflowPublisher.Revision>> history(
      @PathVariable("teamId") String teamId) {
    return ApiResponse.ok(publisher.history(teamId, users.requireCurrentUser().userId()));
  }

  @GetMapping("/schema")
  public ApiResponse<WorkflowPublisher.Editor> schema(@PathVariable("teamId") String team) {
    return ApiResponse.ok(publisher.editor(team, users.requireCurrentUser().userId()));
  }

  @PostMapping("/preview")
  public ApiResponse<com.cimi.teams.definition.api.WorkflowVersions.TaskPolicy> preview(
      @PathVariable("teamId") String team, @RequestBody WorkflowPublisher.Publish input) {
    return ApiResponse.ok(publisher.preview(team, input, users.requireCurrentUser().userId()));
  }

  @GetMapping("/draft")
  public ApiResponse<WorkflowDrafts.Draft> draft(@PathVariable("teamId") String team) {
    return ApiResponse.ok(drafts.read(team, users.requireCurrentUser().userId()));
  }

  @PutMapping("/draft")
  public ApiResponse<WorkflowDrafts.Draft> save(
      @PathVariable("teamId") String team,
      @RequestParam(value = "revision", required = false) String revision,
      @RequestBody WorkflowPublisher.Publish input) {
    return ApiResponse.ok(drafts.save(team, revision, input, users.requireCurrentUser().userId()));
  }

  @PostMapping("/{versionId}/copy")
  public ApiResponse<WorkflowDrafts.Draft> copy(
      @PathVariable("teamId") String team, @PathVariable("versionId") String version) {
    return ApiResponse.ok(drafts.copy(team, version, users.requireCurrentUser().userId()));
  }

  @DeleteMapping("/draft")
  public ApiResponse<Void> delete(
      @PathVariable("teamId") String team, @RequestParam("revision") String revision) {
    drafts.delete(team, revision, users.requireCurrentUser().userId());
    return ApiResponse.ok(null);
  }

  @PostMapping("/draft/publish")
  public ApiResponse<CollabDefinitionDto> publishDraft(
      @PathVariable("teamId") String team, @RequestParam("revision") String revision) {
    return ApiResponse.ok(drafts.publish(team, revision, users.requireCurrentUser().userId()));
  }
}
