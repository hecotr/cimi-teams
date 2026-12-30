package com.cimi.teams.mailbox.adapter;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.cimi.teams.mailbox.api.ActivationDetailDto;
import com.cimi.teams.mailbox.api.ActivationDto;
import com.cimi.teams.mailbox.api.ActivationTimelineEntryDto;
import com.cimi.teams.mailbox.api.MailboxFacade;
import com.cimi.teams.platform.core.context.ActorType;
import com.cimi.teams.platform.security.context.CurrentUserResolver;
import com.cimi.teams.platform.security.principal.TeamsPrincipal;
import com.cimi.teams.platform.web.exception.GlobalExceptionHandler;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

/** {@link ActivationController} REST 接口单元测试（R23 / R27）。 */
class ActivationControllerTest {

  private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 12, 12, 0, 0);

  private MailboxFacade mailboxFacade;
  private CurrentUserResolver currentUserResolver;
  private MockMvc mockMvc;
  private final com.cimi.teams.org.api.OrgFacade org = mock(com.cimi.teams.org.api.OrgFacade.class);

  @BeforeEach
  void setUp() {
    mailboxFacade = mock(MailboxFacade.class);
    currentUserResolver = mock(CurrentUserResolver.class);
    var principal = new TeamsPrincipal("user-1", "alice", "Alice", ActorType.HUMAN, Set.of());
    when(currentUserResolver.resolve()).thenReturn(Optional.of(principal));
    when(currentUserResolver.requireCurrentUser()).thenReturn(principal);
    when(org.isTeamMember("team-1", "user-1")).thenReturn(true);
    mockMvc =
        MockMvcBuilders.standaloneSetup(
                new ActivationController(mailboxFacade, currentUserResolver, org))
            .setControllerAdvice(new GlobalExceptionHandler())
            .build();
  }

  @Test
  void deniesOtherTeamProgress() throws Exception {
    var activation = mock(ActivationDto.class);
    when(activation.teamId()).thenReturn("other-team");
    when(mailboxFacade.getActivationDetail("other"))
        .thenReturn(
            new ActivationDetailDto(activation, List.of(), List.of(), List.of(), List.of()));
    mockMvc.perform(get("/api/v1/activations/other")).andExpect(status().isForbidden());
    mockMvc.perform(post("/api/v1/activations/other:cancel")).andExpect(status().isForbidden());
    mockMvc.perform(get("/api/v1/teams/other-team/activations")).andExpect(status().isForbidden());
  }

  @Test
  void shouldGetActivationDetailCancelAndListByTeam() throws Exception {
    ActivationDto dto =
        new ActivationDto(
            "act-1",
            "req-1",
            "ms-1",
            "member-1",
            "ts-1",
            "team-1",
            "task-1",
            "OPENCODE_ACP",
            "ps-1",
            4L,
            "worker-1",
            "RUNNING",
            1,
            "draft-1",
            1,
            null,
            "NONE",
            null,
            null,
            null,
            null,
            100L,
            50L,
            800L,
            100L,
            NOW,
            NOW,
            null,
            2);
    ActivationDetailDto detail =
        new ActivationDetailDto(
            dto,
            List.of(new ActivationTimelineEntryDto("CLAIMED", NOW)),
            List.of(),
            List.of(),
            List.of());
    when(mailboxFacade.getActivationDetail("act-1")).thenReturn(detail);

    mockMvc
        .perform(get("/api/v1/activations/act-1"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.code").value("OK"))
        .andExpect(jsonPath("$.data.activation.id").value("act-1"))
        .andExpect(jsonPath("$.data.timeline[0].status").value("CLAIMED"));

    ActivationDto cancelled =
        new ActivationDto(
            "act-1",
            "req-1",
            "ms-1",
            "member-1",
            "ts-1",
            "team-1",
            "task-1",
            "OPENCODE_ACP",
            "ps-1",
            4L,
            "worker-1",
            "CANCELLED",
            1,
            "draft-1",
            1,
            "cancelled",
            "NONE",
            false,
            "CANCELLED",
            "user stop",
            null,
            100L,
            50L,
            800L,
            100L,
            NOW,
            NOW,
            NOW,
            2);
    when(mailboxFacade.cancelActivation("act-1", "user stop", "user-1")).thenReturn(cancelled);

    mockMvc
        .perform(
            post("/api/v1/activations/act-1:cancel")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"reason\":\"user stop\"}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.status").value("CANCELLED"));

    when(mailboxFacade.listTeamActivations("team-1", "RUNNING", 20)).thenReturn(List.of(dto));
    mockMvc
        .perform(
            get("/api/v1/teams/team-1/activations").param("status", "RUNNING").param("limit", "20"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data[0].id").value("act-1"));
  }
}
