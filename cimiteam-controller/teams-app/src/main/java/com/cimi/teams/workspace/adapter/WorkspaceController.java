package com.cimi.teams.workspace.adapter;

import com.cimi.teams.bootstrap.ConditionalOnTeamsRole;
import com.cimi.teams.bootstrap.TeamsRole;
import com.cimi.teams.platform.core.error.BizException;
import com.cimi.teams.platform.core.error.CommonErrorCode;
import com.cimi.teams.platform.core.response.ApiResponse;
import com.cimi.teams.platform.security.context.CurrentUserResolver;
import com.cimi.teams.platform.security.principal.TeamsPrincipal;
import com.cimi.teams.workspace.api.ArtifactDto;
import com.cimi.teams.workspace.api.ArtifactVersionDto;
import com.cimi.teams.workspace.api.FileDownloadUrlDto;
import com.cimi.teams.workspace.api.FileLockDto;
import com.cimi.teams.workspace.api.FileUploadInitDto;
import com.cimi.teams.workspace.api.PublishArtifactCommand;
import com.cimi.teams.workspace.api.PublishArtifactResultDto;
import com.cimi.teams.workspace.api.TaskWorkspaceAccess;
import com.cimi.teams.workspace.api.WorkspaceDto;
import com.cimi.teams.workspace.api.WorkspaceFileDto;
import com.cimi.teams.workspace.api.WorkspaceTreeItemDto;
import com.cimi.teams.workspace.application.FileContentResult;
import com.cimi.teams.workspace.application.InitFileUploadCommand;
import com.cimi.teams.workspace.application.WorkspaceApplicationService;
import jakarta.validation.Valid;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/**
 * 文件、Workspace 与产物 REST 控制器（{@code phase1-api.md §10}，FA-001 ~ FA-005、FA-008、FA-009、FA-011、FA-012）。
 *
 * <p>仅在进程启用 {@link TeamsRole#API} 角色时装配。
 */
@RestController
@RequestMapping("/api/v1")
@ConditionalOnTeamsRole(TeamsRole.API)
public class WorkspaceController {

  private static final String HEADER_IDEMPOTENCY_KEY = "Idempotency-Key";

  private final WorkspaceApplicationService workspaceService;
  private final CurrentUserResolver currentUserResolver;
  private final TaskWorkspaceAccess tasks;

  /**
   * 构造 Workspace 控制器。
   *
   * @param workspaceService Workspace 应用服务
   * @param currentUserResolver 当前登录主体解析器
   */
  public WorkspaceController(
      WorkspaceApplicationService workspaceService,
      CurrentUserResolver currentUserResolver,
      TaskWorkspaceAccess tasks) {
    this.tasks = tasks;
    this.workspaceService = workspaceService;
    this.currentUserResolver = currentUserResolver;
  }

  // ==================== §10.1 文件上传与下载（FA-004） ====================

  /**
   * 申请预签名上传地址（FA-004）。
   *
   * @param request 上传初始化请求体
   * @return 预签名上传信息
   */
  @PostMapping("/files:initUpload")
  public ApiResponse<FileUploadInitDto> initUpload(
      @Valid @RequestBody InitFileUploadRequest request) {
    TeamsPrincipal principal = currentUserResolver.requireCurrentUser();
    InitFileUploadCommand command =
        new InitFileUploadCommand(
            request.scopeType(),
            request.scopeId(),
            request.workspaceId(),
            request.relPath(),
            request.name(),
            request.sizeBytes(),
            request.mimeType(),
            request.sha256());
    return ApiResponse.ok(workspaceService.initFileUpload(command, principal.userId()));
  }

  /**
   * 确认文件上传完成，校验大小与哈希后置为 {@code READY}（FA-004）。
   *
   * @param fileId 文件 ID
   * @param request 完成确认请求体（可选）
   * @return 文件元数据 DTO
   */
  @PostMapping("/files/{id}:completeUpload")
  public ApiResponse<WorkspaceFileDto> completeUpload(
      @PathVariable("id") String fileId,
      @Valid @RequestBody(required = false) CompleteFileUploadRequest request) {
    TeamsPrincipal principal = currentUserResolver.requireCurrentUser();
    Long sizeBytes = request == null ? null : request.sizeBytes();
    String sha256 = request == null ? null : request.sha256();
    return ApiResponse.ok(
        workspaceService.completeFileUpload(fileId, sizeBytes, sha256, principal.userId()));
  }

  /**
   * 查询文件元数据信息（FA-004）。
   *
   * @param fileId 文件 ID
   * @return 文件元数据 DTO
   */
  @GetMapping("/files/{id}")
  public ApiResponse<WorkspaceFileDto> getFile(@PathVariable("id") String fileId) {
    TeamsPrincipal principal = currentUserResolver.requireCurrentUser();
    return ApiResponse.ok(workspaceService.getFile(fileId, principal.userId()));
  }

  /**
   * 获取文件短期下载地址（FA-004）。
   *
   * @param fileId 文件 ID
   * @return 预签名下载地址 DTO
   */
  @GetMapping("/files/{id}:downloadUrl")
  public ApiResponse<FileDownloadUrlDto> getFileDownloadUrl(@PathVariable("id") String fileId) {
    TeamsPrincipal principal = currentUserResolver.requireCurrentUser();
    return ApiResponse.ok(workspaceService.getFileDownloadUrl(fileId, principal.userId()));
  }

  // ==================== §10.2 Workspace（FA-001、FA-003、FA-005） ====================

  /**
   * 查询 Workspace 详情（FA-001、FA-003）。
   *
   * @param workspaceId Workspace ID
   * @return Workspace 详情 DTO
   */
  @GetMapping("/workspaces/{id}")
  public ApiResponse<WorkspaceDto> getWorkspace(@PathVariable("id") String workspaceId) {
    TeamsPrincipal principal = currentUserResolver.requireCurrentUser();
    return ApiResponse.ok(
        workspaceService.getWorkspace(workspaceId, principal.userId(), isSuperAdmin(principal)));
  }

  /**
   * 列出 Workspace 目录树（FA-001、FA-003）。
   *
   * @param workspaceId Workspace ID
   * @param path 目录路径（默认 {@code /}）
   * @param depth 递归深度（默认 1）
   * @return 目录树条目列表
   */
  @GetMapping("/workspaces/{id}/tree")
  public ApiResponse<List<WorkspaceTreeItemDto>> listTree(
      @PathVariable("id") String workspaceId,
      @RequestParam(name = "path", defaultValue = "/") String path,
      @RequestParam(name = "depth", defaultValue = "1") int depth) {
    TeamsPrincipal principal = currentUserResolver.requireCurrentUser();
    return ApiResponse.ok(
        workspaceService.listTree(
            workspaceId, path, depth, principal.userId(), isSuperAdmin(principal)));
  }

  /**
   * 预览 Workspace 文本文件（≤ 1 MB，FA-003）。
   *
   * @param workspaceId Workspace ID
   * @param path 文件相对路径
   * @return 文本内容响应
   */
  @GetMapping("/workspaces/{id}/files:content")
  public ApiResponse<Map<String, String>> previewFileContent(
      @PathVariable("id") String workspaceId, @RequestParam("path") String path) {
    TeamsPrincipal principal = currentUserResolver.requireCurrentUser();
    String content =
        workspaceService.previewTextFile(
            workspaceId, path, principal.userId(), isSuperAdmin(principal));
    return ApiResponse.ok(Map.of("path", path, "content", content));
  }

  /**
   * 下载 Workspace 文件流（FA-003）。
   *
   * @param workspaceId Workspace ID
   * @param path 文件相对路径
   * @return 文件字节流响应
   */
  @GetMapping("/workspaces/{id}/files:download")
  public ResponseEntity<byte[]> downloadWorkspaceFile(
      @PathVariable("id") String workspaceId, @RequestParam("path") String path) {
    TeamsPrincipal principal = currentUserResolver.requireCurrentUser();
    FileContentResult file =
        workspaceService.downloadWorkspaceFile(
            workspaceId, path, principal.userId(), isSuperAdmin(principal));
    MediaType mediaType = MediaType.APPLICATION_OCTET_STREAM;
    if (file.mimeType() != null && !file.mimeType().isBlank()) {
      try {
        mediaType = MediaType.parseMediaType(file.mimeType());
      } catch (IllegalArgumentException ex) {
        mediaType = MediaType.APPLICATION_OCTET_STREAM;
      }
    }
    HttpHeaders headers = new HttpHeaders();
    headers.setContentType(mediaType);
    headers.setContentLength(file.sizeBytes());
    headers.setContentDisposition(
        ContentDisposition.attachment().filename(file.fileName(), StandardCharsets.UTF_8).build());
    return ResponseEntity.ok().headers(headers).body(file.content());
  }

  /**
   * 上传文件到 Workspace（multipart，FA-001）。
   *
   * @param workspaceId Workspace ID
   * @param path 目标相对路径
   * @param file 上传文件
   * @return 文件元数据 DTO
   */
  @PostMapping(
      value = "/workspaces/{id}/files:upload",
      consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
  public ApiResponse<WorkspaceFileDto> uploadWorkspaceFile(
      @PathVariable("id") String workspaceId,
      @RequestParam("path") String path,
      @RequestPart("file") MultipartFile file) {
    TeamsPrincipal principal = currentUserResolver.requireCurrentUser();
    byte[] bytes;
    try {
      bytes = file.getBytes();
    } catch (IOException ex) {
      throw new BizException(CommonErrorCode.COMMON_5000, "读取上传文件内容失败", null, ex);
    }
    return ApiResponse.ok(
        workspaceService.uploadWorkspaceFile(
            workspaceId,
            path,
            file.getOriginalFilename(),
            file.getContentType(),
            bytes,
            principal.userId(),
            isSuperAdmin(principal)));
  }

  /**
   * 在 Workspace 中新建目录（FA-001）。
   *
   * @param workspaceId Workspace ID
   * @param request 目录创建请求体
   * @return 新建目录元数据 DTO
   */
  @PostMapping("/workspaces/{id}/folders")
  public ApiResponse<WorkspaceFileDto> createFolder(
      @PathVariable("id") String workspaceId, @Valid @RequestBody CreateFolderRequest request) {
    TeamsPrincipal principal = currentUserResolver.requireCurrentUser();
    return ApiResponse.ok(
        workspaceService.createFolder(
            workspaceId, request.path(), principal.userId(), isSuperAdmin(principal)));
  }

  /**
   * 重命名或移动 Workspace 文件（FA-001）。
   *
   * @param workspaceId Workspace ID
   * @param request 移动请求体
   * @return 移动后的文件元数据 DTO
   */
  @PostMapping("/workspaces/{id}/files:move")
  public ApiResponse<WorkspaceFileDto> moveFile(
      @PathVariable("id") String workspaceId, @Valid @RequestBody MoveFileRequest request) {
    TeamsPrincipal principal = currentUserResolver.requireCurrentUser();
    return ApiResponse.ok(
        workspaceService.moveFile(
            workspaceId,
            request.fromPath(),
            request.toPath(),
            principal.userId(),
            isSuperAdmin(principal)));
  }

  /**
   * 删除 Workspace 文件或目录（FA-001）。
   *
   * @param workspaceId Workspace ID
   * @param path 文件或目录相对路径
   * @return 空成功响应
   */
  @DeleteMapping("/workspaces/{id}/files")
  public ApiResponse<Void> deleteFile(
      @PathVariable("id") String workspaceId, @RequestParam("path") String path) {
    TeamsPrincipal principal = currentUserResolver.requireCurrentUser();
    workspaceService.deleteFile(workspaceId, path, principal.userId(), isSuperAdmin(principal));
    return ApiResponse.ok();
  }

  /**
   * 查询 Workspace 当前有效文件锁列表（FA-005）。
   *
   * @param workspaceId Workspace ID
   * @return 文件锁列表
   */
  @GetMapping("/workspaces/{id}/locks")
  public ApiResponse<List<FileLockDto>> listLocks(@PathVariable("id") String workspaceId) {
    TeamsPrincipal principal = currentUserResolver.requireCurrentUser();
    return ApiResponse.ok(
        workspaceService.listLocks(workspaceId, principal.userId(), isSuperAdmin(principal)));
  }

  /**
   * 人工申请 Workspace 文件锁（FA-005）。
   *
   * @param workspaceId Workspace ID
   * @param request 申请锁请求体
   * @return 文件锁 DTO
   */
  @PostMapping("/workspaces/{id}/locks")
  public ApiResponse<FileLockDto> acquireLock(
      @PathVariable("id") String workspaceId, @Valid @RequestBody AcquireFileLockRequest request) {
    TeamsPrincipal principal = currentUserResolver.requireCurrentUser();
    return ApiResponse.ok(
        workspaceService.acquireFileLockForUser(
            workspaceId,
            request.path(),
            request.ttlSeconds(),
            principal.userId(),
            isSuperAdmin(principal)));
  }

  /**
   * 释放文件锁（持有者）或强制释放（团队管理员，FA-005）。
   *
   * @param workspaceId Workspace ID
   * @param lockId 文件锁 ID
   * @return 释放后的文件锁 DTO
   */
  @DeleteMapping("/workspaces/{id}/locks/{lockId}")
  public ApiResponse<FileLockDto> releaseLock(
      @PathVariable("id") String workspaceId, @PathVariable("lockId") String lockId) {
    TeamsPrincipal principal = currentUserResolver.requireCurrentUser();
    return ApiResponse.ok(
        workspaceService.releaseFileLockForUser(
            workspaceId, lockId, principal.userId(), isSuperAdmin(principal)));
  }

  // ==================== §10.3 产物（FA-008、FA-009、FA-011、FA-012） ====================

  /**
   * 查询任务的产物列表（支持包含子任务产物，TW-025、FA-009）。
   *
   * @param taskId 任务 ID
   * @param includeSubtasks 是否包含子任务产物（默认 {@code true}）
   * @return 产物列表
   */
  @GetMapping("/tasks/{id}/artifacts")
  public ApiResponse<List<ArtifactDto>> listTaskArtifacts(
      @PathVariable("id") String taskId,
      @RequestParam(name = "includeSubtasks", defaultValue = "true") boolean includeSubtasks) {
    TeamsPrincipal principal = currentUserResolver.requireCurrentUser();
    tasks.requireAccess(taskId, principal.userId(), false);
    return ApiResponse.ok(
        workspaceService.listTaskArtifacts(
            taskId, includeSubtasks, principal.userId(), isSuperAdmin(principal)));
  }

  /**
   * 从 Workspace 文件发布产物版本（支持 {@code Idempotency-Key} 幂等，FA-008）。
   *
   * @param taskId 任务 ID
   * @param idempotencyKey 可选幂等键请求头
   * @param request 发布产物请求体
   * @return 发布结果（含产物主体与新版本详情）
   */
  @PostMapping("/tasks/{id}/artifacts:publish")
  public ApiResponse<PublishArtifactResultDto> publishArtifact(
      @PathVariable("id") String taskId,
      @RequestHeader(name = HEADER_IDEMPOTENCY_KEY, required = false) String idempotencyKey,
      @Valid @RequestBody PublishArtifactRequest request) {
    TeamsPrincipal principal = currentUserResolver.requireCurrentUser();
    var scope = tasks.requireAccess(taskId, principal.userId(), true);
    if (!request.workspaceId().equals(scope.workspaceId())
        || (request.teamId() != null && !request.teamId().equals(scope.teamId()))
        || (request.rootTaskId() != null && !request.rootTaskId().equals(scope.rootId())))
      throw new BizException(CommonErrorCode.COMMON_4000, "任务与工作区不匹配");
    PublishArtifactCommand command =
        new PublishArtifactCommand(
            scope.teamId(),
            taskId,
            scope.rootId(),
            request.workspaceId(),
            request.sourcePath(),
            request.artifactId(),
            request.artifactName(),
            request.description(),
            request.note(),
            request.visibility(),
            principal.userId(),
            null,
            idempotencyKey);
    return ApiResponse.ok(workspaceService.publishForUser(command, isSuperAdmin(principal)));
  }

  @GetMapping("/artifact-versions/{versionId}:content")
  public ApiResponse<Map<String, String>> artifactContent(
      @PathVariable("versionId") String versionId) {
    var principal = currentUserResolver.requireCurrentUser();
    return ApiResponse.ok(
        workspaceService.artifactContent(versionId, principal.userId(), isSuperAdmin(principal)));
  }

  /**
   * 查询产物详情（FA-009）。
   *
   * @param artifactId 产物 ID
   * @return 产物详情 DTO
   */
  @GetMapping("/artifacts/{id}")
  public ApiResponse<ArtifactDto> getArtifact(@PathVariable("id") String artifactId) {
    TeamsPrincipal principal = currentUserResolver.requireCurrentUser();
    return ApiResponse.ok(
        workspaceService.getArtifact(artifactId, principal.userId(), isSuperAdmin(principal)));
  }

  /**
   * 修改产物描述与可见范围（FA-011）。
   *
   * @param artifactId 产物 ID
   * @param request 更新请求体
   * @return 更新后的产物 DTO
   */
  @PatchMapping("/artifacts/{id}")
  public ApiResponse<ArtifactDto> updateArtifact(
      @PathVariable("id") String artifactId, @Valid @RequestBody UpdateArtifactRequest request) {
    TeamsPrincipal principal = currentUserResolver.requireCurrentUser();
    return ApiResponse.ok(
        workspaceService.updateArtifact(
            artifactId,
            request.description(),
            request.visibility(),
            request.expectedVersion(),
            principal.userId(),
            isSuperAdmin(principal)));
  }

  /**
   * 查询产物的全部版本历史（FA-009）。
   *
   * @param artifactId 产物 ID
   * @return 产物版本列表
   */
  @GetMapping("/artifacts/{id}/versions")
  public ApiResponse<List<ArtifactVersionDto>> listArtifactVersions(
      @PathVariable("id") String artifactId) {
    TeamsPrincipal principal = currentUserResolver.requireCurrentUser();
    return ApiResponse.ok(
        workspaceService.listArtifactVersions(
            artifactId, principal.userId(), isSuperAdmin(principal)));
  }

  /**
   * 获取产物版本短期下载地址（FA-012）。
   *
   * @param versionId 产物版本 ID
   * @return 预签名下载地址 DTO
   */
  @GetMapping("/artifact-versions/{versionId}:downloadUrl")
  public ApiResponse<FileDownloadUrlDto> getArtifactVersionDownloadUrl(
      @PathVariable("versionId") String versionId) {
    TeamsPrincipal principal = currentUserResolver.requireCurrentUser();
    return ApiResponse.ok(
        workspaceService.getArtifactVersionDownloadUrl(
            versionId, principal.userId(), isSuperAdmin(principal)));
  }

  private static boolean isSuperAdmin(TeamsPrincipal principal) {
    return principal.hasRole(TeamsPrincipal.ROLE_SUPER_ADMIN);
  }
}
