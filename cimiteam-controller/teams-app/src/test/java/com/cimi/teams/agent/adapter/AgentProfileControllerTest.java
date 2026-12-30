package com.cimi.teams.agent.adapter;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.cimi.teams.agent.api.AgentProfileDto;
import com.cimi.teams.agent.api.AgentProviderDto;
import com.cimi.teams.agent.api.SessionPermissionRuleDto;
import com.cimi.teams.agent.application.AgentApplicationService;
import com.cimi.teams.agent.domain.AgentProfileStatus;
import com.cimi.teams.platform.core.context.ActorType;
import com.cimi.teams.platform.security.context.CurrentUserResolver;
import com.cimi.teams.platform.security.principal.TeamsPrincipal;
import com.cimi.teams.platform.web.exception.GlobalExceptionHandler;
import com.cimi.teams.project.api.ProjectFacade;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

/** {@link AgentProfileController} REST 接口单元测试。 */
class AgentProfileControllerTest {

  private AgentApplicationService agentService;
  private CurrentUserResolver currentUserResolver;
  private MockMvc mockMvc;
  private ProjectFacade projects;

  @BeforeEach
  void setUp() {
    agentService = mock(AgentApplicationService.class);
    projects = mock(ProjectFacade.class);
    currentUserResolver = mock(CurrentUserResolver.class);
    when(currentUserResolver.requireCurrentUser())
        .thenReturn(
            new TeamsPrincipal("u-admin", "admin", "Admin", ActorType.HUMAN, Set.of("ADMIN")));
    AgentProfileController controller =
        new AgentProfileController(agentService, currentUserResolver, projects);
    mockMvc =
        MockMvcBuilders.standaloneSetup(controller)
            .setControllerAdvice(new GlobalExceptionHandler())
            .build();
  }

  @Test
  void privateDefinitionAndItsPolicyStayWithOwnerEvenForOtherAdmins() throws Exception {
    when(agentService.scope("private"))
        .thenReturn(new AgentProfileDto.Scope("p", "client", "someone-else"));
    when(projects.isProjectMember("p", "u-admin")).thenReturn(true);

    mockMvc.perform(get("/api/v1/agents/private")).andExpect(status().isForbidden());
    mockMvc
        .perform(get("/api/v1/agent-definitions/private/policy"))
        .andExpect(status().isForbidden());
    mockMvc.perform(post("/api/v1/agents/private:disable")).andExpect(status().isForbidden());
    mockMvc
        .perform(get("/api/v1/agents").param("projectId", "other"))
        .andExpect(status().isForbidden());
  }

  @Test
  void listCreateUpdateAndPolicyEndpointsWorkForAdmin() throws Exception {
    AgentProfileDto dto = sampleProfile("a1", "Java 工程师", "ACTIVE", 1);
    AgentProfileDto updatedPolicy = sampleProfile("a1", "Java 工程师", "ACTIVE", 2);
    when(agentService.listProfiles(null, null, true)).thenReturn(List.of(dto));
    when(agentService.getProfile("a1", true)).thenReturn(dto);
    when(agentService.createProfile(any())).thenReturn(dto);
    when(agentService.updateProfileMetadata(eq("a1"), any())).thenReturn(dto);
    when(agentService.getToolPolicyJson("a1")).thenReturn("{\"default\":\"ask\",\"rules\":[]}");
    when(agentService.updateToolPolicy(eq("a1"), any(), any(), eq(0))).thenReturn(updatedPolicy);
    when(agentService.setProfileStatus("a1", AgentProfileStatus.DISABLED))
        .thenReturn(sampleProfile("a1", "Java 工程师", "DISABLED", 2));

    mockMvc
        .perform(get("/api/v1/agents"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.code").value("OK"))
        .andExpect(jsonPath("$.data[0].id").value("a1"));

    mockMvc
        .perform(
            post("/api/v1/agents")
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    """
                    {
                      "name": "Java 工程师",
                      "description": "负责后端开发",
                      "providerCode": "OPENCODE_ACP",
                      "model": "gateway/claude-sonnet",
                      "instructions": "你是 Java 工程师"
                    }
                    """))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.id").value("a1"));

    mockMvc
        .perform(
            patch("/api/v1/agents/a1")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"Java 资深工程师\",\"expectedVersion\":0}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.code").value("OK"));

    mockMvc
        .perform(get("/api/v1/agents/a1/policy"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.agentId").value("a1"))
        .andExpect(jsonPath("$.data.toolPolicyJson").exists());

    mockMvc
        .perform(
            patch("/api/v1/agents/a1/policy")
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    """
                    {
                      "toolPolicyJson": "{\\"default\\":\\"deny\\",\\"rules\\":[]}",
                      "changeNote": "收紧策略",
                      "expectedVersion": 0
                    }
                    """))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.currentVersionNo").value(2));

    mockMvc
        .perform(post("/api/v1/agents/a1:disable"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.status").value("DISABLED"));
  }

  @Test
  void normalUserCanOnlyReadActiveAgentsAndCannotMutate() throws Exception {
    when(currentUserResolver.requireCurrentUser())
        .thenReturn(new TeamsPrincipal("u1", "alice", "Alice", ActorType.HUMAN, Set.of("USER")));
    when(agentService.listProfiles(null, null, false))
        .thenReturn(List.of(sampleProfile("a1", "Java 工程师", "ACTIVE", 1)));

    mockMvc
        .perform(get("/api/v1/agents"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data[0].status").value("ACTIVE"));

    mockMvc
        .perform(
            post("/api/v1/agents")
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    """
                    {
                      "name": "非法创建",
                      "providerCode": "OPENCODE_ACP",
                      "model": "gateway/claude-sonnet",
                      "instructions": "test"
                    }
                    """))
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.code").value("COMMON_4030"));
  }

  @Test
  void providersAndSessionRuleEndpointsWork() throws Exception {
    AgentProviderDto provider =
        new AgentProviderDto("p1", "OPENCODE_ACP", "OpenCode ACP", "ACTIVE", "{}", "{}", 0);
    SessionPermissionRuleDto rule =
        new SessionPermissionRuleDto(
            "r1",
            "ms-1",
            "bash",
            "git status*",
            "ALLOW_ALWAYS",
            "t1",
            null,
            null,
            LocalDateTime.now());
    when(agentService.listProviders()).thenReturn(List.of(provider));
    when(agentService.listSessionRules("ms-1")).thenReturn(List.of(rule));
    when(agentService.revokeSessionRule("r1", "u-admin")).thenReturn(rule);

    mockMvc
        .perform(get("/api/v1/agent-providers"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data[0].code").value("OPENCODE_ACP"));

    mockMvc
        .perform(get("/api/v1/member-sessions/ms-1/permission-rules"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data[0].toolKind").value("bash"));

    mockMvc
        .perform(post("/api/v1/session-permission-rules/r1:revoke"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.id").value("r1"));
  }

  private static AgentProfileDto sampleProfile(String id, String name, String status, int verNo) {
    return new AgentProfileDto(
        id,
        name,
        "desc",
        null,
        "OPENCODE_ACP",
        status,
        verNo,
        0,
        "gateway/claude-sonnet",
        "instructions",
        "{\"default\":\"ask\",\"rules\":[]}",
        "[]",
        "{\"maxTurnSeconds\":1800}",
        true,
        LocalDateTime.now(),
        LocalDateTime.now());
  }
}
