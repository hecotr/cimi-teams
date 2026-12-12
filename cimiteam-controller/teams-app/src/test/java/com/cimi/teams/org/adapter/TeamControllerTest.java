package com.cimi.teams.org.adapter;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.cimi.teams.bootstrap.ConditionalOnTeamsRole;
import com.cimi.teams.bootstrap.TeamsRole;
import com.cimi.teams.org.api.RemoveTeamMemberResultDto;
import com.cimi.teams.org.api.TeamMemberDto;
import com.cimi.teams.org.api.TeamSummaryDto;
import com.cimi.teams.org.api.TeamValidationResponseDto;
import com.cimi.teams.org.api.TeamVersionDto;
import com.cimi.teams.org.application.OrgApplicationService;
import com.cimi.teams.platform.core.context.ActorType;
import com.cimi.teams.platform.security.context.CurrentUserResolver;
import com.cimi.teams.platform.security.principal.TeamsPrincipal;
import com.cimi.teams.platform.web.exception.GlobalExceptionHandler;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

/** {@link TeamController} REST 接口单元测试。 */
class TeamControllerTest {

  private OrgApplicationService orgService;
  private CurrentUserResolver currentUserResolver;
  private MockMvc mockMvc;

  @BeforeEach
  void setUp() {
    orgService = mock(OrgApplicationService.class);
    currentUserResolver = mock(CurrentUserResolver.class);
    when(currentUserResolver.requireCurrentUser())
        .thenReturn(new TeamsPrincipal("u1", "alice", "Alice", ActorType.HUMAN, Set.of("USER")));
    TeamController controller = new TeamController(orgService, currentUserResolver);
    mockMvc =
        MockMvcBuilders.standaloneSetup(controller)
            .setControllerAdvice(new GlobalExceptionHandler())
            .build();
  }

  @Test
  void controllerIsGatedByApiTeamsRole() {
    ConditionalOnTeamsRole annotation =
        TeamController.class.getAnnotation(ConditionalOnTeamsRole.class);
    assertThat(annotation).isNotNull();
    assertThat(annotation.value()).isEqualTo(TeamsRole.API);
  }

  @Test
  void teamCrudAndLifecycleEndpointsReturnOkEnvelope() throws Exception {
    TeamSummaryDto active = sampleTeam("t1", "ACTIVE");
    TeamSummaryDto disabled = sampleTeam("t1", "DISABLED");
    TeamSummaryDto archived = sampleTeam("t1", "ARCHIVED");

    when(orgService.createTeam(eq("u1"), eq(false), any())).thenReturn(active);
    when(orgService.listTeams(eq("u1"), eq(false), any())).thenReturn(List.of(active));
    when(orgService.getTeamDetail("t1", "u1", false)).thenReturn(active);
    when(orgService.updateTeam(eq("t1"), eq("u1"), eq(false), any())).thenReturn(active);
    when(orgService.disableTeam("t1", "u1", false)).thenReturn(disabled);
    when(orgService.enableTeam("t1", "u1", false)).thenReturn(active);
    when(orgService.archiveTeam("t1", "u1", false)).thenReturn(archived);

    mockMvc
        .perform(
            post("/api/v1/teams")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"projectId\":\"p1\",\"name\":\"接口改造小组\"}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.code").value("OK"))
        .andExpect(jsonPath("$.data.id").value("t1"));

    mockMvc
        .perform(get("/api/v1/teams").param("projectId", "p1").param("scope", "MINE"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data[0].id").value("t1"));

    mockMvc
        .perform(get("/api/v1/teams/t1"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.id").value("t1"));

    mockMvc
        .perform(
            patch("/api/v1/teams/t1")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"新名称\",\"expectedVersion\":0}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.code").value("OK"));

    mockMvc
        .perform(post("/api/v1/teams/t1:disable"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.status").value("DISABLED"));

    mockMvc
        .perform(post("/api/v1/teams/t1:enable"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.status").value("ACTIVE"));

    mockMvc
        .perform(post("/api/v1/teams/t1:archive"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.status").value("ARCHIVED"));

    mockMvc.perform(delete("/api/v1/teams/t1")).andExpect(status().isOk());
    verify(orgService).deleteTeam("t1", "u1", false);
  }

  @Test
  void memberLeaderPauseValidationAndVersionEndpointsWork() throws Exception {
    TeamMemberDto member = sampleMember("m2", "ACTIVE", false);
    TeamMemberDto leader = sampleMember("m2", "ACTIVE", true);
    TeamMemberDto paused = sampleMember("m2", "PAUSED", false);
    TeamVersionDto version =
        new TeamVersionDto("v1", "t1", 1, "{}", "初始版本", "u1", LocalDateTime.now(), true);

    when(orgService.validateTeam("t1", "u1", false))
        .thenReturn(new TeamValidationResponseDto(true, List.of()));
    when(orgService.createVersion(eq("t1"), eq("u1"), eq(false), any())).thenReturn(version);
    when(orgService.listVersions("t1", "u1", false)).thenReturn(List.of(version));
    when(orgService.getVersionDetail("t1", "v1", "u1", false)).thenReturn(version);
    when(orgService.listMembers("t1", "u1", false, null, null)).thenReturn(List.of(member));
    when(orgService.getMemberDetail("t1", "m2", "u1", false)).thenReturn(member);
    when(orgService.addMembers(eq("t1"), eq("u1"), eq(false), any())).thenReturn(List.of(member));
    when(orgService.updateMember(eq("t1"), eq("m2"), eq("u1"), eq(false), any()))
        .thenReturn(member);
    when(orgService.setLeader("t1", "m2", "u1", false)).thenReturn(leader);
    when(orgService.pauseMember("t1", "m2", "u1", false, "维护")).thenReturn(paused);
    when(orgService.resumeMember("t1", "m2", "u1", false, null)).thenReturn(member);
    when(orgService.removeMember("t1", "m2", "u1", false))
        .thenReturn(new RemoveTeamMemberResultDto(true, "m2", List.of(), List.of()));

    mockMvc
        .perform(post("/api/v1/teams/t1:validate"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.valid").value(true));

    mockMvc
        .perform(
            post("/api/v1/teams/t1/versions")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"remark\":\"v1\"}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.versionNo").value(1));

    mockMvc
        .perform(get("/api/v1/teams/t1/versions"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data[0].id").value("v1"));

    mockMvc
        .perform(get("/api/v1/teams/t1/versions/v1"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.confirmed").value(true));

    mockMvc
        .perform(get("/api/v1/teams/t1/members"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data[0].id").value("m2"));

    mockMvc
        .perform(get("/api/v1/teams/t1/members/m2"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.id").value("m2"));

    mockMvc
        .perform(
            post("/api/v1/teams/t1/members")
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    "{\"members\":[{\"type\":\"AGENT\",\"agentDefinitionId\":\"agt-1\",\"displayName\":\"开发 A\"}]}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data[0].id").value("m2"));

    mockMvc
        .perform(
            patch("/api/v1/teams/t1/members/m2")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"responsibility\":\"负责后端\"}"))
        .andExpect(status().isOk());

    mockMvc
        .perform(post("/api/v1/teams/t1/members/m2:setLeader"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.leader").value(true));

    mockMvc.perform(post("/api/v1/teams/t1:clearLeader")).andExpect(status().isOk());
    verify(orgService).clearLeader("t1", "u1", false);

    mockMvc
        .perform(
            post("/api/v1/teams/t1/members/m2:pause")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"reason\":\"维护\"}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.status").value("PAUSED"));

    mockMvc
        .perform(post("/api/v1/teams/t1/members/m2:resume"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.status").value("ACTIVE"));

    mockMvc
        .perform(delete("/api/v1/teams/t1/members/m2"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.removed").value(true));
  }

  private static TeamSummaryDto sampleTeam(String id, String status) {
    LocalDateTime now = LocalDateTime.now();
    return new TeamSummaryDto(
        id,
        "p1",
        "接口改造小组",
        "说明",
        "rocket",
        status,
        "u1",
        "v1",
        "collab-1",
        null,
        false,
        null,
        0,
        1L,
        now,
        now);
  }

  private static TeamMemberDto sampleMember(String id, String status, boolean leader) {
    return new TeamMemberDto(
        id,
        "t1",
        "AGENT",
        null,
        "agt-1",
        "开发 A",
        "MEMBER",
        leader,
        "后端开发",
        status,
        LocalDateTime.now(),
        null,
        0);
  }
}
