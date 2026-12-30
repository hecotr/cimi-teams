package com.cimi.teams.guard.adapter;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.cimi.teams.bootstrap.ConditionalOnTeamsRole;
import com.cimi.teams.bootstrap.TeamsRole;
import com.cimi.teams.guard.api.GuardEventDto;
import com.cimi.teams.guard.api.GuardFacade;
import com.cimi.teams.org.api.OrgFacade;
import com.cimi.teams.platform.core.context.ActorType;
import com.cimi.teams.platform.security.context.CurrentUserResolver;
import com.cimi.teams.platform.security.principal.TeamsPrincipal;
import com.cimi.teams.platform.web.exception.GlobalExceptionHandler;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

/** {@link GuardController} REST 接口与角色装配单元测试。 */
class GuardControllerTest {

  private GuardFacade guardFacade;
  private CurrentUserResolver currentUserResolver;
  private MockMvc mockMvc;

  @BeforeEach
  void setUp() {
    guardFacade = mock(GuardFacade.class);
    currentUserResolver = mock(CurrentUserResolver.class);
    when(currentUserResolver.requireCurrentUser())
        .thenReturn(new TeamsPrincipal("u1", "alice", "Alice", ActorType.HUMAN, Set.of("USER")));
    var org = mock(OrgFacade.class);
    when(org.isTeamMember("team-1", "u1")).thenReturn(true);
    GuardController controller = new GuardController(guardFacade, currentUserResolver, org);
    mockMvc =
        MockMvcBuilders.standaloneSetup(controller)
            .setControllerAdvice(new GlobalExceptionHandler())
            .build();
  }

  @Test
  void rejectNonMember() throws Exception {
    mockMvc.perform(get("/api/v1/teams/team-2/guard-events")).andExpect(status().isForbidden());
  }

  @Test
  void controllerIsGatedByApiRole() {
    ConditionalOnTeamsRole annotation =
        GuardController.class.getAnnotation(ConditionalOnTeamsRole.class);
    assertThat(annotation).isNotNull();
    assertThat(annotation.value()).isEqualTo(TeamsRole.API);
  }

  @Test
  void listGuardEventsReturnsOkEnvelope() throws Exception {
    GuardEventDto dto =
        new GuardEventDto(
            "ge-1",
            "team-1",
            "sess-1",
            "CHAIN_DEPTH",
            "BLOCK",
            "{\"chainDepth\":7}",
            "todo-1",
            false,
            LocalDateTime.of(2026, 12, 12, 12, 0));
    when(guardFacade.listGuardEvents("team-1", 20)).thenReturn(List.of(dto));

    mockMvc
        .perform(get("/api/v1/teams/team-1/guard-events").param("limit", "20"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.code").value("OK"))
        .andExpect(jsonPath("$.data[0].id").value("ge-1"))
        .andExpect(jsonPath("$.data[0].rule").value("CHAIN_DEPTH"))
        .andExpect(jsonPath("$.data[0].todoId").value("todo-1"));
  }
}
