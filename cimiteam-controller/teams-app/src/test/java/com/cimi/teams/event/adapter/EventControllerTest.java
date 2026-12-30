package com.cimi.teams.event.adapter;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.cimi.teams.event.api.EventRecordDto;
import com.cimi.teams.event.api.EventStoreFacade;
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

/** {@link EventController} REST 接口单元测试。 */
class EventControllerTest {

  private EventStoreFacade eventStoreFacade;
  private CurrentUserResolver currentUserResolver;
  private MockMvc mockMvc;

  @BeforeEach
  void setUp() {
    eventStoreFacade = mock(EventStoreFacade.class);
    currentUserResolver = mock(CurrentUserResolver.class);
    when(currentUserResolver.requireCurrentUser())
        .thenReturn(new TeamsPrincipal("u1", "alice", "Alice", ActorType.HUMAN, Set.of("USER")));
    var org = mock(com.cimi.teams.org.api.OrgFacade.class);
    when(org.isTeamMember("team-1", "u1")).thenReturn(true);
    EventController controller = new EventController(eventStoreFacade, currentUserResolver, org);
    mockMvc =
        MockMvcBuilders.standaloneSetup(controller)
            .setControllerAdvice(new GlobalExceptionHandler())
            .build();
  }

  @Test
  void listTeamEventsReturnsEnvelope() throws Exception {
    EventRecordDto record =
        new EventRecordDto(
            "ev-1",
            "task.status_changed",
            1,
            "TASK",
            "task-1",
            2,
            "team-1",
            "sess-1",
            "task-1",
            "u1",
            "USER",
            "{\"to\":\"DONE\"}",
            null,
            null,
            "trace-1",
            LocalDateTime.of(2026, 12, 12, 12, 30, 0));
    when(eventStoreFacade.listEvents("team-1", "task.status_changed", 10))
        .thenReturn(List.of(record));

    mockMvc
        .perform(
            get("/api/v1/teams/team-1/events")
                .param("eventType", "task.status_changed")
                .param("limit", "10"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.code").value("OK"))
        .andExpect(jsonPath("$.data[0].id").value("ev-1"))
        .andExpect(jsonPath("$.data[0].type").value("task.status_changed"));
  }

  @Test
  void outsiderCannotReadEvents() throws Exception {
    mockMvc.perform(get("/api/v1/teams/other/events")).andExpect(status().isForbidden());
  }
}
