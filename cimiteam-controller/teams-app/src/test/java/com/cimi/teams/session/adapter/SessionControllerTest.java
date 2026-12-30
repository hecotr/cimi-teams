package com.cimi.teams.session.adapter;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.cimi.teams.bootstrap.ConditionalOnTeamsRole;
import com.cimi.teams.bootstrap.TeamsRole;
import com.cimi.teams.org.api.OrgFacade;
import com.cimi.teams.platform.core.context.ActorType;
import com.cimi.teams.platform.security.context.CurrentUserResolver;
import com.cimi.teams.platform.security.principal.TeamsPrincipal;
import com.cimi.teams.platform.web.exception.GlobalExceptionHandler;
import com.cimi.teams.session.api.MemberSessionDto;
import com.cimi.teams.session.api.SessionFacade;
import com.cimi.teams.session.api.TeamSessionDto;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

/** {@link SessionController} 只读查询 REST 接口单元测试。 */
class SessionControllerTest {

  private SessionFacade sessionFacade;
  private CurrentUserResolver currentUserResolver;
  private MockMvc mockMvc;

  @BeforeEach
  void setUp() {
    sessionFacade = mock(SessionFacade.class);
    currentUserResolver = mock(CurrentUserResolver.class);
    when(currentUserResolver.requireCurrentUser())
        .thenReturn(new TeamsPrincipal("u-1", "alice", "Alice", ActorType.HUMAN, Set.of("USER")));
    var org = mock(OrgFacade.class);
    when(org.isTeamMember("team-1", "u-1")).thenReturn(true);
    SessionController controller = new SessionController(sessionFacade, currentUserResolver, org);
    mockMvc =
        MockMvcBuilders.standaloneSetup(controller)
            .setControllerAdvice(new GlobalExceptionHandler())
            .build();
  }

  @Test
  void rejectNonMember() throws Exception {
    mockMvc.perform(get("/api/v1/teams/team-2/sessions")).andExpect(status().isForbidden());
  }

  @Test
  void controllerIsGatedByApiRole() {
    ConditionalOnTeamsRole annotation =
        SessionController.class.getAnnotation(ConditionalOnTeamsRole.class);
    assertThat(annotation).isNotNull();
    assertThat(annotation.value()).isEqualTo(TeamsRole.API);
  }

  @Test
  void listTeamSessionsReturnsOkEnvelope() throws Exception {
    LocalDateTime now = LocalDateTime.of(2026, 12, 12, 14, 0, 0);
    TeamSessionDto dto =
        new TeamSessionDto(
            "ts-1",
            "team-1",
            "DISCUSSION",
            "tv-1",
            "def-ver-1",
            "{}",
            null,
            "conv-1",
            "ACTIVE",
            3,
            null,
            1,
            now,
            now);
    when(sessionFacade.listTeamSessions("team-1")).thenReturn(List.of(dto));

    mockMvc
        .perform(get("/api/v1/teams/team-1/sessions"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.code").value("OK"))
        .andExpect(jsonPath("$.data[0].id").value("ts-1"))
        .andExpect(jsonPath("$.data[0].teamId").value("team-1"))
        .andExpect(jsonPath("$.data[0].kind").value("DISCUSSION"))
        .andExpect(jsonPath("$.data[0].status").value("ACTIVE"))
        .andExpect(jsonPath("$.data[0].agentTurnCount").value(3));
  }

  @Test
  void getMemberSessionReturnsDtoOr404WhenAbsent() throws Exception {
    LocalDateTime now = LocalDateTime.of(2026, 12, 12, 14, 0, 0);
    MemberSessionDto dto =
        new MemberSessionDto(
            "ms-1",
            "ts-1",
            "m-agent-1",
            "agent-def-1:v2",
            "OPENCODE_ACP",
            "acp-sess-1",
            "ACTIVE",
            null,
            "worker-1",
            now,
            now.plusMinutes(30),
            null,
            42L,
            now,
            null,
            1,
            now,
            now);
    var teamSession = mock(TeamSessionDto.class);
    when(teamSession.teamId()).thenReturn("team-1");
    when(sessionFacade.findTeamSessionById("ts-1")).thenReturn(Optional.of(teamSession));
    when(sessionFacade.findMemberSessionById("ms-1")).thenReturn(Optional.of(dto));
    when(sessionFacade.findMemberSessionById("ms-missing")).thenReturn(Optional.empty());

    mockMvc
        .perform(get("/api/v1/member-sessions/ms-1"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.code").value("OK"))
        .andExpect(jsonPath("$.data.id").value("ms-1"))
        .andExpect(jsonPath("$.data.providerSessionId").value("acp-sess-1"))
        .andExpect(jsonPath("$.data.consumedSeq").value(42));

    when(teamSession.teamId()).thenReturn("team-2");
    mockMvc.perform(get("/api/v1/member-sessions/ms-1")).andExpect(status().isForbidden());

    mockMvc
        .perform(get("/api/v1/member-sessions/ms-missing"))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.code").value("COMMON_4040"));
  }
}
