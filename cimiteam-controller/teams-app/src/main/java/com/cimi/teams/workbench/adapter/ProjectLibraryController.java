package com.cimi.teams.workbench.adapter;

import com.cimi.teams.bootstrap.ConditionalOnTeamsRole;
import com.cimi.teams.bootstrap.TeamsRole;
import com.cimi.teams.platform.core.error.BizException;
import com.cimi.teams.platform.core.error.CommonErrorCode;
import com.cimi.teams.platform.core.response.ApiResponse;
import com.cimi.teams.platform.security.context.CurrentUserResolver;
import com.cimi.teams.workbench.application.ProjectLibrary;
import com.cimi.teams.workbench.application.ProjectLibrary.Edit;
import com.cimi.teams.workbench.application.ProjectLibrary.Entry;
import com.cimi.teams.workbench.application.ProjectLibrary.Kind;
import java.util.List;
import org.springframework.web.bind.annotation.*;

@RestController
@ConditionalOnTeamsRole(TeamsRole.API)
@RequestMapping("/api/v1/projects/{project}/library")
public class ProjectLibraryController {
  private final CurrentUserResolver current;
  private final ProjectLibrary library;

  public ProjectLibraryController(CurrentUserResolver current, ProjectLibrary library) {
    this.current = current;
    this.library = library;
  }

  private String user() {
    var principal = current.requireCurrentUser();
    if (!principal.isHuman()) throw new BizException(CommonErrorCode.COMMON_4030);
    return principal.userId();
  }

  @GetMapping
  public ApiResponse<List<Entry>> list(@PathVariable String project) {
    return ApiResponse.ok(library.list(project, user()));
  }

  @PutMapping("/{kind}/{key}")
  public ApiResponse<Entry> append(
      @PathVariable String project,
      @PathVariable Kind kind,
      @PathVariable String key,
      @RequestBody Edit edit) {
    return ApiResponse.ok(library.append(project, user(), kind, key, edit));
  }
}
