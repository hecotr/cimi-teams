package com.cimi.teams.search.adapter;

import com.cimi.teams.bootstrap.ConditionalOnTeamsRole;
import com.cimi.teams.bootstrap.TeamsRole;
import com.cimi.teams.platform.core.error.BizException;
import com.cimi.teams.platform.core.error.CommonErrorCode;
import com.cimi.teams.platform.core.response.ApiResponse;
import com.cimi.teams.platform.security.context.CurrentUserResolver;
import com.cimi.teams.search.application.GlobalSearch;
import java.util.List;
import org.springframework.web.bind.annotation.*;

@RestController
@ConditionalOnTeamsRole(TeamsRole.API)
public class GlobalSearchController {
  private final GlobalSearch search;
  private final CurrentUserResolver users;

  public GlobalSearchController(GlobalSearch search, CurrentUserResolver users) {
    this.search = search;
    this.users = users;
  }

  @GetMapping("/api/v1/search")
  public ApiResponse<List<GlobalSearch.Result>> search(
      @RequestParam("q") String q, @RequestParam(name = "limit", required = false) Integer limit) {
    var actor = users.requireCurrentUser();
    if (!actor.isHuman()) throw new BizException(CommonErrorCode.COMMON_4030, "仅限真人搜索");
    return ApiResponse.ok(search.search(actor.userId(), q, limit));
  }
}
