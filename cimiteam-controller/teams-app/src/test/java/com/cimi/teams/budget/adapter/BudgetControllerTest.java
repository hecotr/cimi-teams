package com.cimi.teams.budget.adapter;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.cimi.teams.budget.api.BudgetFacade;
import com.cimi.teams.budget.api.UsageSummaryDto;
import com.cimi.teams.platform.core.context.ActorType;
import com.cimi.teams.platform.security.context.CurrentUserResolver;
import com.cimi.teams.platform.security.principal.TeamsPrincipal;
import com.cimi.teams.platform.web.exception.GlobalExceptionHandler;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

/** {@link BudgetController} REST 接口单元测试。 */
class BudgetControllerTest {

  private BudgetFacade budgetFacade;
  private CurrentUserResolver currentUserResolver;
  private MockMvc mockMvc;

  @BeforeEach
  void setUp() {
    budgetFacade = mock(BudgetFacade.class);
    currentUserResolver = mock(CurrentUserResolver.class);
    when(currentUserResolver.requireCurrentUser())
        .thenReturn(new TeamsPrincipal("u1", "alice", "Alice", ActorType.HUMAN, Set.of("USER")));
    BudgetController controller = new BudgetController(budgetFacade, currentUserResolver);
    mockMvc =
        MockMvcBuilders.standaloneSetup(controller)
            .setControllerAdvice(new GlobalExceptionHandler())
            .build();
  }

  @Test
  void teamAndTaskUsageEndpointsReturnSummaryEnvelopes() throws Exception {
    when(budgetFacade.summarizeTeamUsage("team-1"))
        .thenReturn(
            new UsageSummaryDto("TEAM", "team-1", 4L, 3L, 1L, 4000L, 1000L, 5000L, 9000L, 6200L));
    when(budgetFacade.summarizeTaskUsage("task-1"))
        .thenReturn(
            new UsageSummaryDto("TASK", "task-1", 2L, 2L, 0L, 2000L, 500L, 2500L, 4200L, 3100L));

    mockMvc
        .perform(get("/api/v1/teams/team-1/usage"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.code").value("OK"))
        .andExpect(jsonPath("$.data.scopeType").value("TEAM"))
        .andExpect(jsonPath("$.data.totalTokens").value(5000))
        .andExpect(jsonPath("$.data.totalActiveExecMs").value(6200));

    mockMvc
        .perform(get("/api/v1/tasks/task-1/usage"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.code").value("OK"))
        .andExpect(jsonPath("$.data.scopeType").value("TASK"))
        .andExpect(jsonPath("$.data.totalTokens").value(2500))
        .andExpect(jsonPath("$.data.totalActiveExecMs").value(3100));
  }
}
