package com.cimi.teams.workspace.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.cimi.teams.org.api.OrgFacade;
import com.cimi.teams.org.api.TeamMemberDto;
import com.cimi.teams.platform.core.error.BizException;
import com.cimi.teams.platform.core.error.CommonErrorCode;
import com.cimi.teams.platform.core.error.TeamsErrorCode;
import com.cimi.teams.workspace.api.ArtifactPublishedEvent;
import com.cimi.teams.workspace.api.ArtifactVersionDto;
import com.cimi.teams.workspace.api.FileLockDto;
import com.cimi.teams.workspace.api.FileUploadInitDto;
import com.cimi.teams.workspace.api.PublishArtifactCommand;
import com.cimi.teams.workspace.api.PublishArtifactResultDto;
import com.cimi.teams.workspace.api.RegisterFileCommand;
import com.cimi.teams.workspace.api.WorkspaceDto;
import com.cimi.teams.workspace.api.WorkspaceFileDto;
import com.cimi.teams.workspace.infrastructure.ArtifactEntity;
import com.cimi.teams.workspace.infrastructure.ArtifactMapper;
import com.cimi.teams.workspace.infrastructure.ArtifactVersionEntity;
import com.cimi.teams.workspace.infrastructure.ArtifactVersionMapper;
import com.cimi.teams.workspace.infrastructure.FileLockEntity;
import com.cimi.teams.workspace.infrastructure.FileLockMapper;
import com.cimi.teams.workspace.infrastructure.LocalFileStorageAdapter;
import com.cimi.teams.workspace.infrastructure.WorkspaceEntity;
import com.cimi.teams.workspace.infrastructure.WorkspaceFileEntity;
import com.cimi.teams.workspace.infrastructure.WorkspaceFileMapper;
import com.cimi.teams.workspace.infrastructure.WorkspaceMapper;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.context.ApplicationEventPublisher;

/** {@link WorkspaceApplicationService} 核心用例单元测试。 */
class WorkspaceApplicationServiceTest {

  private static final ZoneId BEIJING = ZoneId.of("Asia/Shanghai");
  private static final Instant FIXED_INSTANT = Instant.parse("2026-12-12T02:00:00Z");

  private WorkspaceMapper workspaceMapper;
  private WorkspaceFileMapper workspaceFileMapper;
  private FileLockMapper fileLockMapper;
  private ArtifactMapper artifactMapper;
  private ArtifactVersionMapper artifactVersionMapper;
  private LocalFileStorageAdapter fileStorageAdapter;
  private OrgFacade orgFacade;
  private ApplicationEventPublisher eventPublisher;
  private WorkspaceApplicationService service;

  @BeforeEach
  void setUp() {
    workspaceMapper = mock(WorkspaceMapper.class);
    workspaceFileMapper = mock(WorkspaceFileMapper.class);
    fileLockMapper = mock(FileLockMapper.class);
    artifactMapper = mock(ArtifactMapper.class);
    artifactVersionMapper = mock(ArtifactVersionMapper.class);
    fileStorageAdapter = new LocalFileStorageAdapter("http://files.internal/v1");
    orgFacade = mock(OrgFacade.class);
    eventPublisher = mock(ApplicationEventPublisher.class);
    Clock fixedClock = Clock.fixed(FIXED_INSTANT, BEIJING);

    service =
        new WorkspaceApplicationService(
            workspaceMapper,
            workspaceFileMapper,
            fileLockMapper,
            artifactMapper,
            artifactVersionMapper,
            fileStorageAdapter,
            orgFacade,
            eventPublisher,
            fixedClock);
  }

  @Test
  void ensureTeamAndTaskWorkspaceAreIdempotent() {
    when(workspaceMapper.selectOne(any())).thenReturn(null);

    WorkspaceDto teamWs = service.ensureTeamWorkspace("team-1", "u1");
    assertThat(teamWs.type()).isEqualTo("TEAM");
    assertThat(teamWs.teamId()).isEqualTo("team-1");
    assertThat(teamWs.taskId()).isNull();
    assertThat(teamWs.rootPath()).isEqualTo("/teams/team-1");
    assertThat(teamWs.status()).isEqualTo("ACTIVE");

    WorkspaceDto taskWs = service.ensureTaskWorkspace("team-1", "task-root-1", "u1");
    assertThat(taskWs.type()).isEqualTo("TASK");
    assertThat(taskWs.taskId()).isEqualTo("task-root-1");
    assertThat(taskWs.rootPath()).isEqualTo("/teams/team-1/tasks/task-root-1");

    verify(workspaceMapper, times(2)).insert(any(WorkspaceEntity.class));
  }

  @Test
  void initAndCompleteFileUploadValidatesSizeAndSha256() {
    InitFileUploadCommand cmd =
        new InitFileUploadCommand(
            "MESSAGE", "conv-1", null, null, "spec.md", 128L, "text/markdown", "abc123");

    FileUploadInitDto init = service.initFileUpload(cmd, "u1");
    assertThat(init.fileId()).isNotBlank();
    assertThat(init.uploadUrl()).contains("/upload/" + init.fileServiceId());
    assertThat(init.uploadMethod()).isEqualTo("PUT");

    WorkspaceFileEntity stored = new WorkspaceFileEntity();
    stored.setId(init.fileId());
    stored.setFileServiceId(init.fileServiceId());
    stored.setName("spec.md");
    stored.setSizeBytes(128L);
    stored.setSha256("abc123");
    stored.setScopeType("MESSAGE");
    stored.setScopeId("conv-1");
    stored.setStatus("UPLOADING");
    stored.setCreateBy("u1");
    when(workspaceFileMapper.selectById(init.fileId())).thenReturn(stored);

    // 哈希不一致 → FILE_4222
    assertThatThrownBy(() -> service.completeFileUpload(init.fileId(), 128L, "wrong-hash", "u1"))
        .isInstanceOf(BizException.class)
        .satisfies(
            ex ->
                assertThat(((BizException) ex).getErrorCode()).isEqualTo(TeamsErrorCode.FILE_4222));

    // 校验通过 → READY
    stored.setStatus("UPLOADING");
    WorkspaceFileDto ready = service.completeFileUpload(init.fileId(), 128L, "abc123", "u1");
    assertThat(ready.status()).isEqualTo("READY");
  }

  @Test
  void fileLockConflictAndExpiredTakeoverAndReleaseWork() {
    WorkspaceEntity ws = activeWorkspace("ws-1", "team-1", "TASK", "task-1");
    when(workspaceMapper.selectById("ws-1")).thenReturn(ws);

    LocalDateTime now = LocalDateTime.ofInstant(FIXED_INSTANT, BEIJING);

    // 1. 首次加锁（无已有锁）→ fencingToken = 1
    when(fileLockMapper.selectOne(any())).thenReturn(null);
    when(fileLockMapper.selectList(any())).thenReturn(List.of());
    FileLockDto first = service.acquireFileLock("ws-1", "docs/api.md", "member-a", "act-1", 300);
    assertThat(first.relPath()).isEqualTo("/docs/api.md");
    assertThat(first.fencingToken()).isEqualTo(1L);
    assertThat(first.status()).isEqualTo("HELD");

    // 2. 其他成员尝试加锁（未过期）→ WSP_4231
    FileLockEntity heldByA = new FileLockEntity();
    heldByA.setId("lock-1");
    heldByA.setWorkspaceId("ws-1");
    heldByA.setRelPath("/docs/api.md");
    heldByA.setHolderMemberId("member-a");
    heldByA.setFencingToken(1L);
    heldByA.setExpiresAt(now.plusSeconds(120));
    heldByA.setStatus("HELD");
    when(fileLockMapper.selectOne(any())).thenReturn(heldByA);

    assertThatThrownBy(
            () -> service.acquireFileLock("ws-1", "/docs/api.md", "member-b", "act-2", 300))
        .isInstanceOf(BizException.class)
        .satisfies(
            ex ->
                assertThat(((BizException) ex).getErrorCode()).isEqualTo(TeamsErrorCode.WSP_4231));

    // 3. 同一持有者续期 → fencingToken 递增为 2
    FileLockDto renewed = service.acquireFileLock("ws-1", "/docs/api.md", "member-a", "act-1", 600);
    assertThat(renewed.fencingToken()).isEqualTo(2L);
    assertThat(renewed.expiresAt()).isEqualTo(now.plusSeconds(600));

    // 4. 锁已过期，member-b 接管 → 旧锁标 EXPIRED，新锁 fencingToken = 3
    heldByA.setExpiresAt(now.minusSeconds(5));
    FileLockDto takenOver =
        service.acquireFileLock("ws-1", "/docs/api.md", "member-b", "act-2", 300);
    assertThat(heldByA.getStatus()).isEqualTo("EXPIRED");
    assertThat(takenOver.holderMemberId()).isEqualTo("member-b");
    assertThat(takenOver.fencingToken()).isEqualTo(3L);

    // 5. 管理员强制释放 → FORCE_RELEASED
    FileLockEntity lockByB = new FileLockEntity();
    lockByB.setId("lock-2");
    lockByB.setWorkspaceId("ws-1");
    lockByB.setRelPath("/docs/api.md");
    lockByB.setHolderMemberId("member-b");
    lockByB.setFencingToken(3L);
    lockByB.setExpiresAt(now.plusSeconds(300));
    lockByB.setStatus("HELD");
    when(fileLockMapper.selectById("lock-2")).thenReturn(lockByB);

    FileLockDto forced = service.releaseFileLock("lock-2", "admin-member", true);
    assertThat(forced.status()).isEqualTo("FORCE_RELEASED");
    assertThat(forced.releasedBy()).isEqualTo("admin-member");
  }

  @Test
  void publishArtifactIncrementsVersionPublishesEventAndTransitionsAcceptanceStatus() {
    WorkspaceEntity ws = activeWorkspace("ws-1", "team-1", "TASK", "root-1");
    when(workspaceMapper.selectById("ws-1")).thenReturn(ws);

    WorkspaceFileEntity sourceFile = new WorkspaceFileEntity();
    sourceFile.setId("file-1");
    sourceFile.setWorkspaceId("ws-1");
    sourceFile.setRelPath("/members/m1/design.md");
    sourceFile.setIsDir(false);
    sourceFile.setFileServiceId("wsf-src-1");
    sourceFile.setName("design.md");
    sourceFile.setSizeBytes(512L);
    sourceFile.setMimeType("text/markdown");
    sourceFile.setSha256("e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855");
    sourceFile.setStatus("READY");
    when(workspaceFileMapper.selectOne(any())).thenReturn(sourceFile);
    when(artifactMapper.selectOne(any())).thenReturn(null);

    // 发布 v1
    PublishArtifactCommand v1Cmd =
        new PublishArtifactCommand(
            "team-1",
            "task-1",
            "root-1",
            "ws-1",
            "/members/m1/design.md",
            null,
            "接口设计文档",
            "API 设计",
            "初版",
            "TEAM",
            "m1",
            "act-1",
            "idem-v1");
    PublishArtifactResultDto v1Res = service.publishArtifactVersion(v1Cmd);
    assertThat(v1Res.artifact().latestVersionNo()).isEqualTo(1);
    assertThat(v1Res.version().versionNo()).isEqualTo(1);
    assertThat(v1Res.version().status()).isEqualTo("PUBLISHED");

    ArgumentCaptor<ArtifactPublishedEvent> eventCaptor =
        ArgumentCaptor.forClass(ArtifactPublishedEvent.class);
    verify(eventPublisher).publishEvent(eventCaptor.capture());
    assertThat(eventCaptor.getValue().versionNo()).isEqualTo(1);
    assertThat(eventCaptor.getValue().eventType()).isEqualTo(ArtifactPublishedEvent.EVENT_TYPE);

    // 基于已有产物续发 v2
    ArtifactEntity existingArtifact = new ArtifactEntity();
    existingArtifact.setId(v1Res.artifact().id());
    existingArtifact.setTeamId("team-1");
    existingArtifact.setTaskId("task-1");
    existingArtifact.setRootTaskId("root-1");
    existingArtifact.setName("接口设计文档");
    existingArtifact.setVisibility("TEAM");
    existingArtifact.setLatestVersionNo(1);
    existingArtifact.setCreatedByMemberId("m1");
    existingArtifact.setVersion(1);
    when(artifactMapper.selectById(existingArtifact.getId())).thenReturn(existingArtifact);
    when(artifactVersionMapper.selectOne(any())).thenReturn(null);

    PublishArtifactCommand v2Cmd =
        new PublishArtifactCommand(
            "team-1",
            "task-1",
            "root-1",
            "ws-1",
            "/members/m1/design.md",
            existingArtifact.getId(),
            "接口设计文档",
            null,
            "补充分页说明",
            "TEAM",
            "m1",
            "act-2",
            "idem-v2");
    PublishArtifactResultDto v2Res = service.publishArtifactVersion(v2Cmd);
    assertThat(v2Res.artifact().latestVersionNo()).isEqualTo(2);
    assertThat(v2Res.version().versionNo()).isEqualTo(2);
    assertThat(v2Res.version().status()).isEqualTo("PUBLISHED");

    // 验收流转：PUBLISHED -> ACCEPTED，再尝试流转抛出 COMMON_4221
    ArtifactVersionEntity verEntity = new ArtifactVersionEntity();
    verEntity.setId(v2Res.version().id());
    verEntity.setArtifactId(existingArtifact.getId());
    verEntity.setVersionNo(2);
    verEntity.setStatus("PUBLISHED");
    verEntity.setPublishedByMemberId("m1");
    when(artifactVersionMapper.selectById(verEntity.getId())).thenReturn(verEntity);

    ArtifactVersionDto accepted =
        service.markArtifactVersionAcceptance(verEntity.getId(), true, "u-acceptor");
    assertThat(accepted.status()).isEqualTo("ACCEPTED");

    assertThatThrownBy(
            () -> service.markArtifactVersionAcceptance(verEntity.getId(), false, "u-acceptor"))
        .isInstanceOf(BizException.class)
        .satisfies(
            ex ->
                assertThat(((BizException) ex).getErrorCode())
                    .isEqualTo(CommonErrorCode.COMMON_4221));
  }

  @Test
  void publishArtifactFailsWhenSourceFileMissing() {
    WorkspaceEntity ws = activeWorkspace("ws-1", "team-1", "TASK", "root-1");
    when(workspaceMapper.selectById("ws-1")).thenReturn(ws);
    when(workspaceFileMapper.selectOne(any())).thenReturn(null);

    PublishArtifactCommand cmd =
        new PublishArtifactCommand(
            "team-1",
            "task-1",
            "root-1",
            "ws-1",
            "/missing.md",
            null,
            "缺失文件",
            null,
            null,
            "TEAM",
            "m1",
            null,
            null);
    assertThatThrownBy(() -> service.publishArtifactVersion(cmd))
        .isInstanceOf(BizException.class)
        .satisfies(
            ex ->
                assertThat(((BizException) ex).getErrorCode()).isEqualTo(TeamsErrorCode.ART_4221));
  }

  @Test
  void uploadPreviewAndRegisterFileWorkWithLocalStorageAdapter() {
    WorkspaceEntity ws = activeWorkspace("ws-1", "team-1", "TEAM", null);
    when(workspaceMapper.selectById("ws-1")).thenReturn(ws);
    when(orgFacade.isTeamMember("team-1", "u1")).thenReturn(true);
    when(orgFacade.findHumanMember("team-1", "u1"))
        .thenReturn(
            Optional.of(
                new TeamMemberDto(
                    "m1",
                    "team-1",
                    "HUMAN",
                    "u1",
                    null,
                    "Alice",
                    "MEMBER",
                    false,
                    null,
                    "ACTIVE",
                    LocalDateTime.now(),
                    null,
                    0)));
    when(fileLockMapper.selectOne(any())).thenReturn(null);
    when(workspaceFileMapper.selectOne(any())).thenReturn(null);

    byte[] payload = "# Hello Workspace".getBytes(StandardCharsets.UTF_8);
    WorkspaceFileDto uploaded =
        service.uploadWorkspaceFile(
            "ws-1", "/docs/readme.md", "readme.md", "text/markdown", payload, "u1", false);
    assertThat(uploaded.relPath()).isEqualTo("/docs/readme.md");
    assertThat(uploaded.sha256()).hasSize(64);

    WorkspaceFileEntity stored = new WorkspaceFileEntity();
    stored.setId(uploaded.id());
    stored.setWorkspaceId("ws-1");
    stored.setRelPath("/docs/readme.md");
    stored.setIsDir(false);
    stored.setFileServiceId(uploaded.fileServiceId());
    stored.setName("readme.md");
    stored.setSizeBytes((long) payload.length);
    stored.setMimeType("text/markdown");
    stored.setStatus("READY");
    when(workspaceFileMapper.selectOne(any())).thenReturn(stored);

    String preview = service.previewTextFile("ws-1", "/docs/readme.md", "u1", false);
    assertThat(preview).isEqualTo("# Hello Workspace");

    // registerFile 也应规范化路径
    when(workspaceFileMapper.selectOne(any())).thenReturn(null);
    WorkspaceFileDto registered =
        service.registerFile(
            new RegisterFileCommand(
                "ws-1",
                "notes/plan.md",
                "fs-99",
                "plan.md",
                64L,
                "text/markdown",
                "hash1",
                "TEAM",
                "team-1",
                "u1"));
    assertThat(registered.relPath()).isEqualTo("/notes/plan.md");
    assertThat(registered.status()).isEqualTo("READY");
  }

  private static WorkspaceEntity activeWorkspace(
      String id, String teamId, String type, String taskId) {
    WorkspaceEntity ws = new WorkspaceEntity();
    ws.setId(id);
    ws.setTeamId(teamId);
    ws.setType(type);
    ws.setTaskId(taskId);
    ws.setRootPath("/teams/" + teamId);
    ws.setStatus("ACTIVE");
    return ws;
  }
}
