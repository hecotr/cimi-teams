package com.cimi.teams.project.adapter;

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

import com.cimi.teams.platform.core.context.ActorType;
import com.cimi.teams.platform.security.context.CurrentUserResolver;
import com.cimi.teams.platform.security.principal.TeamsPrincipal;
import com.cimi.teams.platform.web.exception.GlobalExceptionHandler;
import com.cimi.teams.project.api.ProjectMemberDto;
import com.cimi.teams.project.api.ProjectSummaryDto;
import com.cimi.teams.project.application.ProjectApplicationService;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

/** {@link ProjectController} REST 接口单元测试。 */
class ProjectControllerTest {

  private ProjectApplicationService projectService;
  private CurrentUserResolver currentUserResolver;
  private MockMvc mockMvc;

  @BeforeEach
  void setUp() {
    projectService = mock(ProjectApplicationService.class);
    currentUserResolver = mock(CurrentUserResolver.class);
    when(currentUserResolver.requireCurrentUser())
        .thenReturn(new TeamsPrincipal("u1", "alice", "Alice", ActorType.HUMAN, Set.of("USER")));
    ProjectController controller = new ProjectController(projectService, currentUserResolver);
    mockMvc =
        MockMvcBuilders.standaloneSetup(controller)
            .setControllerAdvice(new GlobalExceptionHandler())
            .build();
  }

  @Test
  void createProjectReturnsOkEnvelope() throws Exception {
    ProjectSummaryDto dto = sampleProject("p1", "CONN-AUTH", "连接器改造", "ACTIVE");
    when(projectService.createProject(eq("u1"), any())).thenReturn(dto);

    mockMvc
        .perform(
            post("/api/v1/projects")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"code\":\"CONN-AUTH\",\"name\":\"连接器改造\",\"description\":\"说明\"}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.code").value("OK"))
        .andExpect(jsonPath("$.data.id").value("p1"))
        .andExpect(jsonPath("$.data.code").value("CONN-AUTH"));
  }

  @Test
  void listAndGetAndUpdateAndArchiveEndpointsWork() throws Exception {
    ProjectSummaryDto dto = sampleProject("p1", "CONN-AUTH", "连接器改造", "ACTIVE");
    ProjectSummaryDto archived = sampleProject("p1", "CONN-AUTH", "连接器改造", "ARCHIVED");
    when(projectService.listMyProjects(eq("u1"), any())).thenReturn(List.of(dto));
    when(projectService.getProjectDetail("p1", "u1", false)).thenReturn(dto);
    when(projectService.updateProject(eq("p1"), eq("u1"), eq(false), any())).thenReturn(dto);
    when(projectService.archiveProject("p1", "u1", false)).thenReturn(archived);
    when(projectService.unarchiveProject("p1", "u1", false)).thenReturn(dto);

    mockMvc
        .perform(get("/api/v1/projects").param("status", "ACTIVE"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data[0].id").value("p1"));

    mockMvc
        .perform(get("/api/v1/projects/p1"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.id").value("p1"));

    mockMvc
        .perform(
            patch("/api/v1/projects/p1")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"新名称\",\"expectedVersion\":1}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.code").value("OK"));

    mockMvc
        .perform(post("/api/v1/projects/p1:archive"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.status").value("ARCHIVED"));

    mockMvc
        .perform(post("/api/v1/projects/p1:unarchive"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.status").value("ACTIVE"));
  }

  @Test
  void memberEndpointsWork() throws Exception {
    ProjectMemberDto memberDto =
        new ProjectMemberDto("m2", "p1", "u2", "MEMBER", LocalDateTime.now());
    ProjectMemberDto adminDto =
        new ProjectMemberDto("m2", "p1", "u2", "ADMIN", LocalDateTime.now());
    when(projectService.listMembers("p1", "u1", false)).thenReturn(List.of(memberDto));
    when(projectService.addMembers(eq("p1"), eq("u1"), eq(false), any()))
        .thenReturn(List.of(memberDto));
    when(projectService.updateMemberRole("p1", "u2", "ADMIN", "u1", false)).thenReturn(adminDto);

    mockMvc
        .perform(get("/api/v1/projects/p1/members"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data[0].userId").value("u2"));

    mockMvc
        .perform(
            post("/api/v1/projects/p1/members")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"members\":[{\"userId\":\"u2\",\"role\":\"MEMBER\"}]}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data[0].role").value("MEMBER"));

    mockMvc
        .perform(
            patch("/api/v1/projects/p1/members/u2")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"role\":\"ADMIN\"}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.role").value("ADMIN"));

    mockMvc
        .perform(delete("/api/v1/projects/p1/members/u2"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.code").value("OK"));

    verify(projectService).removeMember("p1", "u2", "u1", false);
  }

  private static ProjectSummaryDto sampleProject(
      String id, String code, String name, String status) {
    LocalDateTime now = LocalDateTime.now();
    return new ProjectSummaryDto(
        id, code, name, "说明", "u1", status, "OWNER", 0L, null, null, now, now, 0);
  }
}
