package com.cimi.teams.workspace.adapter;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.cimi.teams.platform.core.context.ActorType;
import com.cimi.teams.platform.security.context.CurrentUserResolver;
import com.cimi.teams.platform.security.principal.TeamsPrincipal;
import com.cimi.teams.platform.web.exception.GlobalExceptionHandler;
import com.cimi.teams.workspace.api.ArtifactDto;
import com.cimi.teams.workspace.api.ArtifactVersionDto;
import com.cimi.teams.workspace.api.FileDownloadUrlDto;
import com.cimi.teams.workspace.api.FileLockDto;
import com.cimi.teams.workspace.api.FileUploadInitDto;
import com.cimi.teams.workspace.api.PublishArtifactResultDto;
import com.cimi.teams.workspace.api.TaskWorkspaceAccess;
import com.cimi.teams.workspace.api.WorkspaceDto;
import com.cimi.teams.workspace.api.WorkspaceFileDto;
import com.cimi.teams.workspace.api.WorkspaceTreeItemDto;
import com.cimi.teams.workspace.application.FileContentResult;
import com.cimi.teams.workspace.application.WorkspaceApplicationService;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

/** {@link WorkspaceController} REST 接口单元测试（覆盖 {@code phase1-api.md §10} 全部端点）。 */
class WorkspaceControllerTest {

  private WorkspaceApplicationService workspaceService;
  private CurrentUserResolver currentUserResolver;
  private MockMvc mockMvc;

  @BeforeEach
  void setUp() {
    workspaceService = mock(WorkspaceApplicationService.class);
    currentUserResolver = mock(CurrentUserResolver.class);
    when(currentUserResolver.requireCurrentUser())
        .thenReturn(new TeamsPrincipal("u1", "alice", "Alice", ActorType.HUMAN, Set.of("USER")));
    var tasks = mock(TaskWorkspaceAccess.class);
    when(tasks.requireAccess("tk1", "u1", true))
        .thenReturn(new TaskWorkspaceAccess.Scope("team-1", "tk1", "ws1"));
    WorkspaceController controller =
        new WorkspaceController(workspaceService, currentUserResolver, tasks);
    mockMvc =
        MockMvcBuilders.standaloneSetup(controller)
            .setControllerAdvice(new GlobalExceptionHandler())
            .build();
  }

  @Test
  void fileUploadAndDownloadEndpointsWork() throws Exception {
    FileUploadInitDto initDto =
        new FileUploadInitDto("f1", "fs-1", "http://files/up/fs-1", "PUT", Map.of(), 600);
    WorkspaceFileDto fileDto = sampleFile("f1", null, null, "doc.md");
    FileDownloadUrlDto dlDto = new FileDownloadUrlDto("f1", "doc.md", "http://files/dl/fs-1", 600);

    when(workspaceService.initFileUpload(any(), eq("u1"))).thenReturn(initDto);
    when(workspaceService.completeFileUpload("f1", 120L, "abc", "u1")).thenReturn(fileDto);
    when(workspaceService.getFile("f1", "u1")).thenReturn(fileDto);
    when(workspaceService.getFileDownloadUrl("f1", "u1")).thenReturn(dlDto);

    mockMvc
        .perform(
            post("/api/v1/files:initUpload")
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    "{\"scopeType\":\"MESSAGE\",\"scopeId\":\"c1\",\"name\":\"doc.md\",\"sizeBytes\":120}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.code").value("OK"))
        .andExpect(jsonPath("$.data.fileId").value("f1"));

    mockMvc
        .perform(
            post("/api/v1/files/f1:completeUpload")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"sizeBytes\":120,\"sha256\":\"abc\"}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.status").value("READY"));

    mockMvc
        .perform(get("/api/v1/files/f1"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.name").value("doc.md"));

    mockMvc
        .perform(get("/api/v1/files/f1:downloadUrl"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.downloadUrl").value("http://files/dl/fs-1"));
  }

  @Test
  void workspaceBrowseUploadMoveDeleteAndLockEndpointsWork() throws Exception {
    LocalDateTime now = LocalDateTime.now();
    WorkspaceDto wsDto =
        new WorkspaceDto("ws1", "TASK", "t1", "tk1", "/teams/t1/tasks/tk1", "ACTIVE", null, now);
    WorkspaceTreeItemDto itemDto =
        new WorkspaceTreeItemDto("/design.md", "design.md", false, 64L, now, null, true);
    WorkspaceFileDto fileDto = sampleFile("f2", "ws1", "/design.md", "design.md");
    FileLockDto lockDto =
        new FileLockDto(
            "lk1",
            "ws1",
            "/design.md",
            "m1",
            null,
            1L,
            now.plusMinutes(5),
            "HELD",
            null,
            null,
            now);
    FileLockDto releasedLock =
        new FileLockDto(
            "lk1",
            "ws1",
            "/design.md",
            "m1",
            null,
            1L,
            now.plusMinutes(5),
            "RELEASED",
            now,
            "m1",
            now);

    when(workspaceService.getWorkspace("ws1", "u1", false)).thenReturn(wsDto);
    when(workspaceService.listTree("ws1", "/", 1, "u1", false)).thenReturn(List.of(itemDto));
    when(workspaceService.previewTextFile("ws1", "/design.md", "u1", false)).thenReturn("# Title");
    when(workspaceService.downloadWorkspaceFile("ws1", "/design.md", "u1", false))
        .thenReturn(
            new FileContentResult(
                "f2",
                "design.md",
                "text/markdown",
                7L,
                "# Title".getBytes(StandardCharsets.UTF_8)));
    when(workspaceService.uploadWorkspaceFile(
            eq("ws1"), eq("/design.md"), eq("design.md"), any(), any(), eq("u1"), eq(false)))
        .thenReturn(fileDto);
    when(workspaceService.createFolder("ws1", "/docs", "u1", false)).thenReturn(fileDto);
    when(workspaceService.moveFile("ws1", "/design.md", "/docs/design.md", "u1", false))
        .thenReturn(fileDto);
    when(workspaceService.listLocks("ws1", "u1", false)).thenReturn(List.of(lockDto));
    when(workspaceService.acquireFileLockForUser("ws1", "/design.md", 300, "u1", false))
        .thenReturn(lockDto);
    when(workspaceService.releaseFileLockForUser("ws1", "lk1", "u1", false))
        .thenReturn(releasedLock);

    mockMvc
        .perform(get("/api/v1/workspaces/ws1"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.id").value("ws1"));

    mockMvc
        .perform(get("/api/v1/workspaces/ws1/tree").param("path", "/").param("depth", "1"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data[0].path").value("/design.md"));

    mockMvc
        .perform(get("/api/v1/workspaces/ws1/files:content").param("path", "/design.md"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.content").value("# Title"));

    mockMvc
        .perform(get("/api/v1/workspaces/ws1/files:download").param("path", "/design.md"))
        .andExpect(status().isOk())
        .andExpect(content().string("# Title"));

    MockMultipartFile multipartFile =
        new MockMultipartFile(
            "file", "design.md", "text/markdown", "# Title".getBytes(StandardCharsets.UTF_8));
    mockMvc
        .perform(
            multipart("/api/v1/workspaces/ws1/files:upload")
                .file(multipartFile)
                .param("path", "/design.md"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.id").value("f2"));

    mockMvc
        .perform(
            post("/api/v1/workspaces/ws1/folders")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"path\":\"/docs\"}"))
        .andExpect(status().isOk());

    mockMvc
        .perform(
            post("/api/v1/workspaces/ws1/files:move")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"fromPath\":\"/design.md\",\"toPath\":\"/docs/design.md\"}"))
        .andExpect(status().isOk());

    mockMvc
        .perform(delete("/api/v1/workspaces/ws1/files").param("path", "/docs/design.md"))
        .andExpect(status().isOk());
    verify(workspaceService).deleteFile("ws1", "/docs/design.md", "u1", false);

    mockMvc
        .perform(get("/api/v1/workspaces/ws1/locks"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data[0].id").value("lk1"));

    mockMvc
        .perform(
            post("/api/v1/workspaces/ws1/locks")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"path\":\"/design.md\",\"ttlSeconds\":300}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.fencingToken").value(1));

    mockMvc
        .perform(delete("/api/v1/workspaces/ws1/locks/lk1"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.status").value("RELEASED"));
  }

  @Test
  void artifactEndpointsWork() throws Exception {
    LocalDateTime now = LocalDateTime.now();
    ArtifactVersionDto ver =
        new ArtifactVersionDto(
            "v1",
            "a1",
            1,
            "/design.md",
            "art-1",
            "sha",
            100L,
            "text/markdown",
            "初版",
            "PUBLISHED",
            "u1",
            null,
            now);
    ArtifactDto art =
        new ArtifactDto("a1", "t1", "tk1", "tk1", "接口设计", "说明", "TEAM", 1, ver, "u1", now, 0);
    PublishArtifactResultDto pubRes = new PublishArtifactResultDto(art, ver);
    FileDownloadUrlDto dlDto =
        new FileDownloadUrlDto("v1", "design.md", "http://files/dl/art-1", 600);

    when(workspaceService.listTaskArtifacts("tk1", true, "u1", false)).thenReturn(List.of(art));
    when(workspaceService.publishForUser(any(), eq(false))).thenReturn(pubRes);
    when(workspaceService.getArtifact("a1", "u1", false)).thenReturn(art);
    when(workspaceService.updateArtifact("a1", "新说明", "TASK_MEMBERS", 0, "u1", false))
        .thenReturn(art);
    when(workspaceService.listArtifactVersions("a1", "u1", false)).thenReturn(List.of(ver));
    when(workspaceService.getArtifactVersionDownloadUrl("v1", "u1", false)).thenReturn(dlDto);

    mockMvc
        .perform(get("/api/v1/tasks/tk1/artifacts").param("includeSubtasks", "true"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data[0].id").value("a1"));

    mockMvc
        .perform(
            post("/api/v1/tasks/tk1/artifacts:publish")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"workspaceId\":\"ws2\",\"sourcePath\":\"/design.md\"}"))
        .andExpect(status().isBadRequest());

    mockMvc
        .perform(
            post("/api/v1/tasks/tk1/artifacts:publish")
                .header("Idempotency-Key", "idem-1")
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    "{\"workspaceId\":\"ws1\",\"sourcePath\":\"/design.md\",\"artifactName\":\"接口设计\",\"visibility\":\"TEAM\"}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.version.versionNo").value(1));

    mockMvc
        .perform(get("/api/v1/artifacts/a1"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.name").value("接口设计"));

    mockMvc
        .perform(
            patch("/api/v1/artifacts/a1")
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    "{\"description\":\"新说明\",\"visibility\":\"TASK_MEMBERS\",\"expectedVersion\":0}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.id").value("a1"));

    mockMvc
        .perform(get("/api/v1/artifacts/a1/versions"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data[0].status").value("PUBLISHED"));

    mockMvc
        .perform(get("/api/v1/artifact-versions/v1:downloadUrl"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.downloadUrl").value("http://files/dl/art-1"));
  }

  private static WorkspaceFileDto sampleFile(
      String id, String workspaceId, String relPath, String name) {
    LocalDateTime now = LocalDateTime.now();
    return new WorkspaceFileDto(
        id,
        workspaceId,
        relPath,
        false,
        "fs-" + id,
        name,
        120L,
        "text/markdown",
        "abc",
        "TEAM",
        "t1",
        "READY",
        "u1",
        now,
        now);
  }
}
