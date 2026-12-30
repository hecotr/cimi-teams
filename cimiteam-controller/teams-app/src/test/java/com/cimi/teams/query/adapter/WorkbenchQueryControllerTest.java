package com.cimi.teams.query.adapter;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

import com.cimi.teams.platform.core.context.ActorType;
import com.cimi.teams.platform.core.response.ApiResponse;
import com.cimi.teams.platform.security.context.CurrentUserResolver;
import com.cimi.teams.platform.security.principal.TeamsPrincipal;
import com.cimi.teams.query.api.PersonalWorkbenchDto;
import com.cimi.teams.query.api.TeamWorkbenchDto;
import com.cimi.teams.query.api.WorkbenchQueryFacade;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/** {@link WorkbenchQueryController} 单元测试。 */
@ExtendWith(MockitoExtension.class)
class WorkbenchQueryControllerTest {

  @Mock private WorkbenchQueryFacade workbenchQueryFacade;
  @Mock private CurrentUserResolver currentUserResolver;

  private WorkbenchQueryController controller;

  @BeforeEach
  void setUp() {
    controller = new WorkbenchQueryController(workbenchQueryFacade, currentUserResolver);
    when(currentUserResolver.requireCurrentUser())
        .thenReturn(new TeamsPrincipal("u-1", "alice", "爱丽丝", ActorType.HUMAN, Set.of("USER")));
  }

  @Test
  void workbenchEndpointsDelegateToFacade() {
    when(workbenchQueryFacade.getPersonalWorkbench("u-1", null, null))
        .thenReturn(
            new PersonalWorkbenchDto(
                "u-1", 2L, 0L, Map.of(), 5, false, "5", List.of(), List.of(), List.of()));
    when(workbenchQueryFacade.getTeamWorkbench("u-1", "team-1", false))
        .thenReturn(
            new TeamWorkbenchDto(
                "team-1", "研发组", "ACTIVE", "prj-1", "一期", "conv-1", 1L, 3, 1, 0, 0, 1, List.of(),
                Map.of(), Map.of()));

    ApiResponse<PersonalWorkbenchDto> meResp = controller.getMyWorkbench(null, null);
    assertThat(meResp.data().openTodoCount()).isEqualTo(2L);

    ApiResponse<TeamWorkbenchDto> teamResp = controller.getTeamWorkbench("team-1");
    assertThat(teamResp.data().teamId()).isEqualTo("team-1");
  }
}
