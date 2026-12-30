package com.cimi.teams.workspace.application;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.cimi.teams.org.api.OrgFacade;
import com.cimi.teams.org.api.TeamMemberDto;
import com.cimi.teams.platform.core.error.BizException;
import com.cimi.teams.platform.core.error.CommonErrorCode;
import com.cimi.teams.platform.core.error.TeamsErrorCode;
import com.cimi.teams.platform.core.id.IdGenerator;
import com.cimi.teams.workspace.api.ArtifactDto;
import com.cimi.teams.workspace.api.ArtifactPublishedEvent;
import com.cimi.teams.workspace.api.ArtifactVersionDto;
import com.cimi.teams.workspace.api.FileDownloadUrlDto;
import com.cimi.teams.workspace.api.FileLockDto;
import com.cimi.teams.workspace.api.FileUploadInitDto;
import com.cimi.teams.workspace.api.PublishArtifactCommand;
import com.cimi.teams.workspace.api.PublishArtifactResultDto;
import com.cimi.teams.workspace.api.RegisterFileCommand;
import com.cimi.teams.workspace.api.WorkspaceDto;
import com.cimi.teams.workspace.api.WorkspaceFacade;
import com.cimi.teams.workspace.api.WorkspaceFileDto;
import com.cimi.teams.workspace.api.WorkspaceTreeItemDto;
import com.cimi.teams.workspace.domain.ArtifactVersionCommand;
import com.cimi.teams.workspace.domain.ArtifactVersionStatus;
import com.cimi.teams.workspace.domain.ArtifactVisibility;
import com.cimi.teams.workspace.domain.FileLockStatus;
import com.cimi.teams.workspace.domain.FileScopeType;
import com.cimi.teams.workspace.domain.FileStatus;
import com.cimi.teams.workspace.domain.WorkspacePathRules;
import com.cimi.teams.workspace.domain.WorkspaceStatus;
import com.cimi.teams.workspace.domain.WorkspaceType;
import com.cimi.teams.workspace.infrastructure.ArtifactEntity;
import com.cimi.teams.workspace.infrastructure.ArtifactMapper;
import com.cimi.teams.workspace.infrastructure.ArtifactVersionEntity;
import com.cimi.teams.workspace.infrastructure.ArtifactVersionMapper;
import com.cimi.teams.workspace.infrastructure.FileLockEntity;
import com.cimi.teams.workspace.infrastructure.FileLockMapper;
import com.cimi.teams.workspace.infrastructure.FileStorageAdapter;
import com.cimi.teams.workspace.infrastructure.WorkspaceEntity;
import com.cimi.teams.workspace.infrastructure.WorkspaceFileEntity;
import com.cimi.teams.workspace.infrastructure.WorkspaceFileMapper;
import com.cimi.teams.workspace.infrastructure.WorkspaceMapper;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Workspace、文件元数据、文件锁与产物管理应用服务。
 *
 * <p>实现 {@link WorkspaceFacade} 对外门面契约以及一期全部用例（FA-001 ~ FA-005、FA-007 ~ FA-009、FA-011、FA-012）。
 * 跨模块仅通过 {@link OrgFacade}（{@code org.api}）校验团队成员身份，所有底层文件存储与预签名 URL 均委托给 {@link
 * FileStorageAdapter}。
 */
@Service
public class WorkspaceApplicationService implements WorkspaceFacade {

  private static final ZoneId BEIJING_ZONE = ZoneId.of("Asia/Shanghai");
  private static final String ROLE_OWNER = "OWNER";
  private static final String ROLE_ADMIN = "ADMIN";
  private static final String ROLE_OBSERVER = "OBSERVER";
  private static final String DEFAULT_OCTET_STREAM = "application/octet-stream";
  private static final String FOLDER_MIME_TYPE = "inode/directory";
  private static final String SYSTEM_ACTOR = "system";

  private final WorkspaceMapper workspaceMapper;
  private final WorkspaceFileMapper workspaceFileMapper;
  private final FileLockMapper fileLockMapper;
  private final ArtifactMapper artifactMapper;
  private final ArtifactVersionMapper artifactVersionMapper;
  private final FileStorageAdapter fileStorageAdapter;
  private final OrgFacade orgFacade;
  private final ApplicationEventPublisher eventPublisher;
  private final Clock clock;

  /**
   * Spring 注入构造器，默认使用北京时间时钟（{@code Asia/Shanghai}）。
   *
   * @param workspaceMapper Workspace Mapper
   * @param workspaceFileMapper 文件元数据 Mapper
   * @param fileLockMapper 文件锁 Mapper
   * @param artifactMapper 产物 Mapper
   * @param artifactVersionMapper 产物版本 Mapper
   * @param fileStorageAdapter 文件存储适配器
   * @param orgFacade 组织团队对外门面
   * @param eventPublisher Spring 领域事件发布器
   */
  @Autowired
  public WorkspaceApplicationService(
      WorkspaceMapper workspaceMapper,
      WorkspaceFileMapper workspaceFileMapper,
      FileLockMapper fileLockMapper,
      ArtifactMapper artifactMapper,
      ArtifactVersionMapper artifactVersionMapper,
      FileStorageAdapter fileStorageAdapter,
      OrgFacade orgFacade,
      ApplicationEventPublisher eventPublisher) {
    this(
        workspaceMapper,
        workspaceFileMapper,
        fileLockMapper,
        artifactMapper,
        artifactVersionMapper,
        fileStorageAdapter,
        orgFacade,
        eventPublisher,
        Clock.system(BEIJING_ZONE));
  }

  /**
   * 支持自定义时钟的构造器（供单元测试精确控制文件锁过期时间）。
   *
   * @param workspaceMapper Workspace Mapper
   * @param workspaceFileMapper 文件元数据 Mapper
   * @param fileLockMapper 文件锁 Mapper
   * @param artifactMapper 产物 Mapper
   * @param artifactVersionMapper 产物版本 Mapper
   * @param fileStorageAdapter 文件存储适配器
   * @param orgFacade 组织团队对外门面
   * @param eventPublisher Spring 领域事件发布器
   * @param clock 时钟实例
   */
  public WorkspaceApplicationService(
      WorkspaceMapper workspaceMapper,
      WorkspaceFileMapper workspaceFileMapper,
      FileLockMapper fileLockMapper,
      ArtifactMapper artifactMapper,
      ArtifactVersionMapper artifactVersionMapper,
      FileStorageAdapter fileStorageAdapter,
      OrgFacade orgFacade,
      ApplicationEventPublisher eventPublisher,
      Clock clock) {
    this.workspaceMapper = workspaceMapper;
    this.workspaceFileMapper = workspaceFileMapper;
    this.fileLockMapper = fileLockMapper;
    this.artifactMapper = artifactMapper;
    this.artifactVersionMapper = artifactVersionMapper;
    this.fileStorageAdapter = fileStorageAdapter;
    this.orgFacade = orgFacade;
    this.eventPublisher = eventPublisher;
    this.clock = Objects.requireNonNull(clock, "clock must not be null");
  }

  // ==================== Workspace 生命周期（FA-001、FA-002、FA-007） ====================

  @Override
  @Transactional
  public WorkspaceDto ensureTeamWorkspace(String teamId, String operatorId) {
    requireNonBlank(teamId, "teamId 不能为空");
    WorkspaceEntity existing =
        workspaceMapper.selectOne(
            new LambdaQueryWrapper<WorkspaceEntity>()
                .eq(WorkspaceEntity::getTeamId, teamId)
                .eq(WorkspaceEntity::getType, WorkspaceType.TEAM.name()));
    if (existing != null) {
      return toWorkspaceDto(existing);
    }
    WorkspaceEntity entity = new WorkspaceEntity();
    entity.setId(IdGenerator.nextId());
    entity.setType(WorkspaceType.TEAM.name());
    entity.setTeamId(teamId);
    entity.setTaskId(null);
    entity.setRootPath(WorkspacePathRules.buildTeamRootPath(teamId));
    entity.setStatus(WorkspaceStatus.ACTIVE.name());
    applyAuditOnCreate(entity, operatorId);
    workspaceMapper.insert(entity);
    return toWorkspaceDto(entity);
  }

  @Override
  @Transactional
  public WorkspaceDto ensureTaskWorkspace(String teamId, String rootTaskId, String operatorId) {
    requireNonBlank(teamId, "teamId 不能为空");
    requireNonBlank(rootTaskId, "rootTaskId 不能为空");
    WorkspaceEntity existing =
        workspaceMapper.selectOne(
            new LambdaQueryWrapper<WorkspaceEntity>()
                .eq(WorkspaceEntity::getTaskId, rootTaskId)
                .eq(WorkspaceEntity::getType, WorkspaceType.TASK.name()));
    if (existing != null) {
      return toWorkspaceDto(existing);
    }
    WorkspaceEntity entity = new WorkspaceEntity();
    entity.setId(IdGenerator.nextId());
    entity.setType(WorkspaceType.TASK.name());
    entity.setTeamId(teamId);
    entity.setTaskId(rootTaskId);
    entity.setRootPath(WorkspacePathRules.buildTaskRootPath(teamId, rootTaskId));
    entity.setStatus(WorkspaceStatus.ACTIVE.name());
    applyAuditOnCreate(entity, operatorId);
    workspaceMapper.insert(entity);
    return toWorkspaceDto(entity);
  }

  /**
   * 获取 Workspace 详情（FA-001、FA-003）。
   *
   * @param workspaceId Workspace ID
   * @param operatorUserId 当前用户 ID
   * @param superAdmin 是否平台超级管理员
   * @return Workspace DTO
   */
  public WorkspaceDto getWorkspace(String workspaceId, String operatorUserId, boolean superAdmin) {
    WorkspaceEntity workspace = requireWorkspace(workspaceId);
    requireTeamMember(workspace.getTeamId(), operatorUserId, superAdmin);
    return toWorkspaceDto(workspace);
  }

  /**
   * 归档 Workspace（转为只读，FA-007）。
   *
   * @param workspaceId Workspace ID
   * @param operatorId 操作者 ID
   * @return 归档后的 Workspace DTO
   */
  @Transactional
  public WorkspaceDto archiveWorkspace(String workspaceId, String operatorId) {
    WorkspaceEntity workspace = requireWorkspace(workspaceId);
    if (WorkspaceStatus.ARCHIVED.name().equals(workspace.getStatus())) {
      return toWorkspaceDto(workspace);
    }
    LocalDateTime now = nowBeijing();
    workspace.setStatus(WorkspaceStatus.ARCHIVED.name());
    workspace.setArchivedAt(now);
    applyAuditOnUpdate(workspace, operatorId, now);
    workspaceMapper.updateById(workspace);
    return toWorkspaceDto(workspace);
  }

  // ==================== 文件上传与下载适配（§10.1，FA-004） ====================

  /**
   * 申请预签名上传地址并创建 {@code UPLOADING} 文件记录（FA-004）。
   *
   * @param command 初始化上传命令
   * @param operatorUserId 当前用户 ID
   * @return 预签名上传信息
   */
  @Transactional
  public FileUploadInitDto initFileUpload(InitFileUploadCommand command, String operatorUserId) {
    Objects.requireNonNull(command, "command must not be null");
    FileScopeType scopeType = FileScopeType.fromCode(command.scopeType());
    requireNonBlank(command.scopeId(), "scopeId 不能为空");
    String fileName = WorkspacePathRules.validateFileName(command.name());
    WorkspacePathRules.validateFileSize(
        command.sizeBytes(), WorkspacePathRules.MAX_UPLOAD_SIZE_BYTES);

    String normalizedRelPath = null;
    if (command.workspaceId() != null && !command.workspaceId().isBlank()) {
      WorkspaceEntity workspace = requireWorkspace(command.workspaceId());
      WorkspacePathRules.assertWorkspaceActive(WorkspaceStatus.fromCode(workspace.getStatus()));
      normalizedRelPath =
          command.relPath() != null && !command.relPath().isBlank()
              ? WorkspacePathRules.normalizeFilePath(command.relPath())
              : WorkspacePathRules.normalizeFilePath("/" + fileName);
    }

    String fileId = IdGenerator.nextId();
    String fileServiceId = "fs-" + IdGenerator.nextId();
    String mimeType =
        command.mimeType() == null || command.mimeType().isBlank()
            ? DEFAULT_OCTET_STREAM
            : command.mimeType().trim();

    WorkspaceFileEntity entity = new WorkspaceFileEntity();
    entity.setId(fileId);
    entity.setWorkspaceId(command.workspaceId());
    entity.setRelPath(normalizedRelPath);
    entity.setIsDir(false);
    entity.setFileServiceId(fileServiceId);
    entity.setName(fileName);
    entity.setSizeBytes(command.sizeBytes());
    entity.setMimeType(mimeType);
    entity.setSha256(command.sha256());
    entity.setScopeType(scopeType.name());
    entity.setScopeId(command.scopeId());
    entity.setStatus(FileStatus.UPLOADING.name());
    applyAuditOnCreate(entity, operatorUserId);
    workspaceFileMapper.insert(entity);

    FileStorageAdapter.PresignedUploadResult presigned =
        fileStorageAdapter.generateUploadUrl(
            fileServiceId,
            fileName,
            mimeType,
            command.sizeBytes(),
            WorkspacePathRules.DEFAULT_PRESIGNED_TTL_SECONDS);

    return new FileUploadInitDto(
        fileId,
        fileServiceId,
        presigned.uploadUrl(),
        presigned.uploadMethod(),
        presigned.uploadHeaders(),
        presigned.expiresIn());
  }

  /**
   * 确认文件上传完成，校验大小与 SHA-256 后置为 {@code READY}（FA-004）。
   *
   * @param fileId 文件 ID
   * @param actualSizeBytes 实际上传大小（可选）
   * @param actualSha256 实际 SHA-256（可选）
   * @param operatorUserId 当前用户 ID
   * @return 更新后的文件元数据 DTO
   */
  @Transactional
  public WorkspaceFileDto completeFileUpload(
      String fileId, Long actualSizeBytes, String actualSha256, String operatorUserId) {
    WorkspaceFileEntity entity = requireFile(fileId);
    if (entity.getCreateBy() != null
        && !entity.getCreateBy().isBlank()
        && !entity.getCreateBy().equals(operatorUserId)) {
      throw new BizException(CommonErrorCode.COMMON_4030, "仅上传者可以确认上传完成");
    }
    if (FileStatus.READY.name().equals(entity.getStatus())) {
      return toWorkspaceFileDto(entity);
    }

    if (actualSizeBytes != null && !actualSizeBytes.equals(entity.getSizeBytes())) {
      markFileFailed(entity, operatorUserId);
      throw new BizException(TeamsErrorCode.FILE_4222, "上传文件大小与申报不一致");
    }
    if (actualSha256 != null
        && !actualSha256.isBlank()
        && entity.getSha256() != null
        && !entity.getSha256().isBlank()
        && !entity.getSha256().equalsIgnoreCase(actualSha256.trim())) {
      markFileFailed(entity, operatorUserId);
      throw new BizException(TeamsErrorCode.FILE_4222, "上传文件 SHA-256 哈希校验失败");
    }

    if (actualSha256 != null && !actualSha256.isBlank()) {
      entity.setSha256(actualSha256.trim().toLowerCase());
    }
    entity.setStatus(FileStatus.READY.name());
    applyAuditOnUpdate(entity, operatorUserId, nowBeijing());
    workspaceFileMapper.updateById(entity);
    return toWorkspaceFileDto(entity);
  }

  /**
   * 查询单个文件元数据（FA-004）。
   *
   * @param fileId 文件 ID
   * @param operatorUserId 当前用户 ID
   * @return 文件 DTO
   */
  public WorkspaceFileDto getFile(String fileId, String operatorUserId) {
    WorkspaceFileEntity entity = requireFile(fileId);
    return toWorkspaceFileDto(entity);
  }

  /**
   * 获取文件短期预签名下载地址（FA-004）。
   *
   * @param fileId 文件 ID
   * @param operatorUserId 当前用户 ID
   * @return 预签名下载地址 DTO
   */
  public FileDownloadUrlDto getFileDownloadUrl(String fileId, String operatorUserId) {
    WorkspaceFileEntity entity = requireFile(fileId);
    if (!FileStatus.READY.name().equals(entity.getStatus())) {
      throw new BizException(CommonErrorCode.COMMON_4221, "文件尚未上传就绪");
    }
    FileStorageAdapter.PresignedDownloadResult presigned =
        fileStorageAdapter.generateDownloadUrl(
            entity.getFileServiceId(),
            entity.getName(),
            WorkspacePathRules.DEFAULT_PRESIGNED_TTL_SECONDS);
    return new FileDownloadUrlDto(
        entity.getId(), entity.getName(), presigned.downloadUrl(), presigned.expiresIn());
  }

  @Override
  @Transactional
  public WorkspaceFileDto registerFile(RegisterFileCommand command) {
    Objects.requireNonNull(command, "command must not be null");
    FileScopeType scopeType = FileScopeType.fromCode(command.scopeType());
    requireNonBlank(command.scopeId(), "scopeId 不能为空");
    String fileName = WorkspacePathRules.validateFileName(command.name());
    WorkspacePathRules.validateFileSize(
        command.sizeBytes(), WorkspacePathRules.MAX_UPLOAD_SIZE_BYTES);

    String normalizedRelPath = null;
    if (command.workspaceId() != null && !command.workspaceId().isBlank()) {
      WorkspaceEntity workspace = requireWorkspace(command.workspaceId());
      WorkspacePathRules.assertWorkspaceActive(WorkspaceStatus.fromCode(workspace.getStatus()));
      normalizedRelPath = WorkspacePathRules.normalizeFilePath(command.relPath());
      WorkspaceFileEntity existing =
          findWorkspaceFileByPath(command.workspaceId(), normalizedRelPath);
      if (existing != null) {
        existing.setName(fileName);
        existing.setSizeBytes(command.sizeBytes());
        existing.setMimeType(command.mimeType());
        existing.setSha256(command.sha256());
        existing.setStatus(FileStatus.READY.name());
        if (command.fileServiceId() != null && !command.fileServiceId().isBlank()) {
          existing.setFileServiceId(command.fileServiceId());
        }
        applyAuditOnUpdate(existing, command.operatorId(), nowBeijing());
        workspaceFileMapper.updateById(existing);
        return toWorkspaceFileDto(existing);
      }
    }

    WorkspaceFileEntity entity = new WorkspaceFileEntity();
    entity.setId(IdGenerator.nextId());
    entity.setWorkspaceId(command.workspaceId());
    entity.setRelPath(normalizedRelPath);
    entity.setIsDir(false);
    entity.setFileServiceId(
        command.fileServiceId() != null && !command.fileServiceId().isBlank()
            ? command.fileServiceId()
            : "fs-" + IdGenerator.nextId());
    entity.setName(fileName);
    entity.setSizeBytes(command.sizeBytes());
    entity.setMimeType(
        command.mimeType() == null || command.mimeType().isBlank()
            ? DEFAULT_OCTET_STREAM
            : command.mimeType());
    entity.setSha256(command.sha256());
    entity.setScopeType(scopeType.name());
    entity.setScopeId(command.scopeId());
    entity.setStatus(FileStatus.READY.name());
    applyAuditOnCreate(entity, command.operatorId());
    workspaceFileMapper.insert(entity);
    return toWorkspaceFileDto(entity);
  }

  // ==================== Workspace 目录浏览与文件操作（§10.2，FA-001、FA-003） ====================

  @Override
  public List<WorkspaceFileDto> listWorkspaceFiles(String workspaceId, String pathPrefix) {
    requireWorkspace(workspaceId);
    String normalizedPrefix = WorkspacePathRules.normalizeDirectoryPath(pathPrefix);
    List<WorkspaceFileEntity> allFiles =
        workspaceFileMapper.selectList(
            new LambdaQueryWrapper<WorkspaceFileEntity>()
                .eq(WorkspaceFileEntity::getWorkspaceId, workspaceId)
                .orderByAsc(WorkspaceFileEntity::getRelPath));
    return allFiles.stream()
        .filter(
            f ->
                "/".equals(normalizedPrefix)
                    || (f.getRelPath() != null
                        && (f.getRelPath().equals(normalizedPrefix)
                            || f.getRelPath().startsWith(normalizedPrefix + "/"))))
        .map(this::toWorkspaceFileDto)
        .toList();
  }

  /**
   * 列出 Workspace 目录树，并附带每个文件的当前有效锁状态（FA-001、FA-003）。
   *
   * @param workspaceId Workspace ID
   * @param rawPath 目录路径（默认 {@code /}）
   * @param depth 递归深度（默认 1）
   * @param operatorUserId 当前用户 ID
   * @param superAdmin 是否平台超级管理员
   * @return 目录树条目列表
   */
  public List<WorkspaceTreeItemDto> listTree(
      String workspaceId, String rawPath, int depth, String operatorUserId, boolean superAdmin) {
    WorkspaceEntity workspace = requireWorkspace(workspaceId);
    requireTeamMember(workspace.getTeamId(), operatorUserId, superAdmin);
    String dirPath = WorkspacePathRules.normalizeDirectoryPath(rawPath);
    int effectiveDepth = Math.max(1, Math.min(depth, 10));
    boolean writable =
        WorkspaceStatus.ACTIVE.name().equals(workspace.getStatus())
            && canWriteWorkspace(workspace.getTeamId(), operatorUserId, superAdmin);

    List<WorkspaceFileEntity> files =
        workspaceFileMapper.selectList(
            new LambdaQueryWrapper<WorkspaceFileEntity>()
                .eq(WorkspaceFileEntity::getWorkspaceId, workspaceId));

    LocalDateTime now = nowBeijing();
    Map<String, FileLockDto> activeLocksByPath = loadActiveLocksByPath(workspaceId, now);

    return files.stream()
        .filter(
            f -> WorkspacePathRules.isWithinDirectoryDepth(dirPath, f.getRelPath(), effectiveDepth))
        .sorted(
            Comparator.comparing((WorkspaceFileEntity f) -> !Boolean.TRUE.equals(f.getIsDir()))
                .thenComparing(WorkspaceFileEntity::getRelPath))
        .map(
            f ->
                new WorkspaceTreeItemDto(
                    f.getRelPath(),
                    f.getName(),
                    Boolean.TRUE.equals(f.getIsDir()),
                    f.getSizeBytes() == null ? 0L : f.getSizeBytes(),
                    f.getUpdateTime() != null ? f.getUpdateTime() : f.getCreateTime(),
                    activeLocksByPath.get(f.getRelPath()),
                    writable))
        .toList();
  }

  /**
   * 预览 Workspace 文本文件内容（大小上限 1 MB，FA-003）。
   *
   * @param workspaceId Workspace ID
   * @param rawPath 文件相对路径
   * @param operatorUserId 当前用户 ID
   * @param superAdmin 是否平台超级管理员
   * @return UTF-8 文本内容
   */
  public String previewTextFile(
      String workspaceId, String rawPath, String operatorUserId, boolean superAdmin) {
    WorkspaceEntity workspace = requireWorkspace(workspaceId);
    requireTeamMember(workspace.getTeamId(), operatorUserId, superAdmin);
    String path = WorkspacePathRules.normalizeFilePath(rawPath);
    WorkspaceFileEntity file = requireWorkspaceFile(workspaceId, path);
    if (Boolean.TRUE.equals(file.getIsDir())) {
      throw new BizException(CommonErrorCode.COMMON_4221, "目录不支持文本预览");
    }
    WorkspacePathRules.validateFileSize(
        file.getSizeBytes() == null ? 0L : file.getSizeBytes(),
        WorkspacePathRules.MAX_PREVIEW_SIZE_BYTES);
    byte[] bytes = fileStorageAdapter.loadContent(file.getFileServiceId()).orElse(new byte[0]);
    return new String(bytes, StandardCharsets.UTF_8);
  }

  /**
   * 下载 Workspace 文件字节流（FA-003）。
   *
   * @param workspaceId Workspace ID
   * @param rawPath 文件相对路径
   * @param operatorUserId 当前用户 ID
   * @param superAdmin 是否平台超级管理员
   * @return 文件内容结果
   */
  public FileContentResult downloadWorkspaceFile(
      String workspaceId, String rawPath, String operatorUserId, boolean superAdmin) {
    WorkspaceEntity workspace = requireWorkspace(workspaceId);
    requireTeamMember(workspace.getTeamId(), operatorUserId, superAdmin);
    String path = WorkspacePathRules.normalizeFilePath(rawPath);
    WorkspaceFileEntity file = requireWorkspaceFile(workspaceId, path);
    if (Boolean.TRUE.equals(file.getIsDir())) {
      throw new BizException(CommonErrorCode.COMMON_4221, "目录不支持直接下载");
    }
    byte[] bytes = fileStorageAdapter.loadContent(file.getFileServiceId()).orElse(new byte[0]);
    return new FileContentResult(
        file.getId(),
        file.getName(),
        file.getMimeType() == null ? DEFAULT_OCTET_STREAM : file.getMimeType(),
        bytes.length,
        bytes);
  }

  /**
   * 上传文件到 Workspace（校验写权限、路径安全、大小上限与文件锁，FA-001）。
   *
   * @param workspaceId Workspace ID
   * @param rawPath 目标相对路径
   * @param fileName 文件名（为空时取路径末段）
   * @param mimeType MIME 类型
   * @param content 文件字节内容
   * @param operatorUserId 当前用户 ID
   * @param superAdmin 是否平台超级管理员
   * @return 文件元数据 DTO
   */
  @Transactional
  public WorkspaceFileDto uploadWorkspaceFile(
      String workspaceId,
      String rawPath,
      String fileName,
      String mimeType,
      byte[] content,
      String operatorUserId,
      boolean superAdmin) {
    WorkspaceEntity workspace = requireWorkspace(workspaceId);
    WorkspacePathRules.assertWorkspaceActive(WorkspaceStatus.fromCode(workspace.getStatus()));
    String actorMemberId = requireWriteMemberId(workspace.getTeamId(), operatorUserId, superAdmin);
    String path = WorkspacePathRules.normalizeFilePath(rawPath);
    byte[] safeBytes = content == null ? new byte[0] : content;
    WorkspacePathRules.validateFileSize(safeBytes.length, WorkspacePathRules.MAX_UPLOAD_SIZE_BYTES);
    assertPathNotLockedByOther(workspaceId, path, actorMemberId);

    String resolvedName =
        fileName != null && !fileName.isBlank()
            ? WorkspacePathRules.validateFileName(fileName)
            : WorkspacePathRules.extractFileName(path);
    String sha256 = fileStorageAdapter.computeSha256(safeBytes);
    String effectiveMime =
        mimeType == null || mimeType.isBlank() ? DEFAULT_OCTET_STREAM : mimeType.trim();

    WorkspaceFileEntity existing = findWorkspaceFileByPath(workspaceId, path);
    if (existing != null) {
      if (Boolean.TRUE.equals(existing.getIsDir())) {
        throw new BizException(CommonErrorCode.COMMON_4091, "目标路径已存在同名目录: " + path);
      }
      fileStorageAdapter.storeContent(existing.getFileServiceId(), safeBytes);
      existing.setName(resolvedName);
      existing.setSizeBytes((long) safeBytes.length);
      existing.setMimeType(effectiveMime);
      existing.setSha256(sha256);
      existing.setStatus(FileStatus.READY.name());
      applyAuditOnUpdate(existing, operatorUserId, nowBeijing());
      workspaceFileMapper.updateById(existing);
      return toWorkspaceFileDto(existing);
    }

    String fileServiceId = "wsf-" + IdGenerator.nextId();
    fileStorageAdapter.storeContent(fileServiceId, safeBytes);

    WorkspaceFileEntity entity = new WorkspaceFileEntity();
    entity.setId(IdGenerator.nextId());
    entity.setWorkspaceId(workspaceId);
    entity.setRelPath(path);
    entity.setIsDir(false);
    entity.setFileServiceId(fileServiceId);
    entity.setName(resolvedName);
    entity.setSizeBytes((long) safeBytes.length);
    entity.setMimeType(effectiveMime);
    entity.setSha256(sha256);
    entity.setScopeType(
        WorkspaceType.TASK.name().equals(workspace.getType())
            ? FileScopeType.TASK.name()
            : FileScopeType.TEAM.name());
    entity.setScopeId(
        WorkspaceType.TASK.name().equals(workspace.getType())
            ? workspace.getTaskId()
            : workspace.getTeamId());
    entity.setStatus(FileStatus.READY.name());
    applyAuditOnCreate(entity, operatorUserId);
    workspaceFileMapper.insert(entity);
    return toWorkspaceFileDto(entity);
  }

  /**
   * 在 Workspace 中新建目录（FA-001）。
   *
   * @param workspaceId Workspace ID
   * @param rawPath 目录路径
   * @param operatorUserId 当前用户 ID
   * @param superAdmin 是否平台超级管理员
   * @return 目录条目 DTO
   */
  @Transactional
  public WorkspaceFileDto createFolder(
      String workspaceId, String rawPath, String operatorUserId, boolean superAdmin) {
    WorkspaceEntity workspace = requireWorkspace(workspaceId);
    WorkspacePathRules.assertWorkspaceActive(WorkspaceStatus.fromCode(workspace.getStatus()));
    requireWriteMemberId(workspace.getTeamId(), operatorUserId, superAdmin);
    String path = WorkspacePathRules.normalizeFilePath(rawPath);

    WorkspaceFileEntity existing = findWorkspaceFileByPath(workspaceId, path);
    if (existing != null) {
      throw new BizException(CommonErrorCode.COMMON_4091, "目录或文件已存在: " + path);
    }

    WorkspaceFileEntity folder = new WorkspaceFileEntity();
    folder.setId(IdGenerator.nextId());
    folder.setWorkspaceId(workspaceId);
    folder.setRelPath(path);
    folder.setIsDir(true);
    folder.setFileServiceId("dir-" + IdGenerator.nextId());
    folder.setName(WorkspacePathRules.extractFileName(path));
    folder.setSizeBytes(0L);
    folder.setMimeType(FOLDER_MIME_TYPE);
    folder.setScopeType(
        WorkspaceType.TASK.name().equals(workspace.getType())
            ? FileScopeType.TASK.name()
            : FileScopeType.TEAM.name());
    folder.setScopeId(
        WorkspaceType.TASK.name().equals(workspace.getType())
            ? workspace.getTaskId()
            : workspace.getTeamId());
    folder.setStatus(FileStatus.READY.name());
    applyAuditOnCreate(folder, operatorUserId);
    workspaceFileMapper.insert(folder);
    return toWorkspaceFileDto(folder);
  }

  /**
   * 移动或重命名 Workspace 文件（校验源与目标路径均未被他人锁定，FA-001）。
   *
   * @param workspaceId Workspace ID
   * @param fromRawPath 源路径
   * @param toRawPath 目标路径
   * @param operatorUserId 当前用户 ID
   * @param superAdmin 是否平台超级管理员
   * @return 移动后的文件 DTO
   */
  @Transactional
  public WorkspaceFileDto moveFile(
      String workspaceId,
      String fromRawPath,
      String toRawPath,
      String operatorUserId,
      boolean superAdmin) {
    WorkspaceEntity workspace = requireWorkspace(workspaceId);
    WorkspacePathRules.assertWorkspaceActive(WorkspaceStatus.fromCode(workspace.getStatus()));
    String actorMemberId = requireWriteMemberId(workspace.getTeamId(), operatorUserId, superAdmin);
    String fromPath = WorkspacePathRules.normalizeFilePath(fromRawPath);
    String toPath = WorkspacePathRules.normalizeFilePath(toRawPath);

    WorkspaceFileEntity source = requireWorkspaceFile(workspaceId, fromPath);
    if (fromPath.equals(toPath)) {
      return toWorkspaceFileDto(source);
    }
    assertPathNotLockedByOther(workspaceId, fromPath, actorMemberId);
    assertPathNotLockedByOther(workspaceId, toPath, actorMemberId);

    WorkspaceFileEntity conflict = findWorkspaceFileByPath(workspaceId, toPath);
    if (conflict != null) {
      throw new BizException(CommonErrorCode.COMMON_4091, "目标路径已存在文件: " + toPath);
    }

    source.setRelPath(toPath);
    source.setName(WorkspacePathRules.extractFileName(toPath));
    applyAuditOnUpdate(source, operatorUserId, nowBeijing());
    workspaceFileMapper.updateById(source);
    return toWorkspaceFileDto(source);
  }

  /**
   * 删除 Workspace 文件或目录（校验未被他人锁定，FA-001）。
   *
   * @param workspaceId Workspace ID
   * @param rawPath 目标路径
   * @param operatorUserId 当前用户 ID
   * @param superAdmin 是否平台超级管理员
   */
  @Transactional
  public void deleteFile(
      String workspaceId, String rawPath, String operatorUserId, boolean superAdmin) {
    WorkspaceEntity workspace = requireWorkspace(workspaceId);
    WorkspacePathRules.assertWorkspaceActive(WorkspaceStatus.fromCode(workspace.getStatus()));
    String actorMemberId = requireWriteMemberId(workspace.getTeamId(), operatorUserId, superAdmin);
    String path = WorkspacePathRules.normalizeFilePath(rawPath);

    WorkspaceFileEntity file = requireWorkspaceFile(workspaceId, path);
    assertPathNotLockedByOther(workspaceId, path, actorMemberId);
    workspaceFileMapper.deleteById(file.getId());
    if (!Boolean.TRUE.equals(file.getIsDir())) {
      fileStorageAdapter.deleteContent(file.getFileServiceId());
    }
  }

  // ==================== 文件锁管理（§10.2，FA-005） ====================

  /**
   * 查询 Workspace 当前有效的文件锁列表（自动过滤已过期锁，FA-005）。
   *
   * @param workspaceId Workspace ID
   * @param operatorUserId 当前用户 ID
   * @param superAdmin 是否平台超级管理员
   * @return 有效文件锁列表
   */
  public List<FileLockDto> listLocks(
      String workspaceId, String operatorUserId, boolean superAdmin) {
    WorkspaceEntity workspace = requireWorkspace(workspaceId);
    requireTeamMember(workspace.getTeamId(), operatorUserId, superAdmin);
    LocalDateTime now = nowBeijing();
    List<FileLockEntity> heldLocks =
        fileLockMapper.selectList(
            new LambdaQueryWrapper<FileLockEntity>()
                .eq(FileLockEntity::getWorkspaceId, workspaceId)
                .eq(FileLockEntity::getStatus, FileLockStatus.HELD.name())
                .orderByAsc(FileLockEntity::getRelPath));
    return heldLocks.stream()
        .filter(lock -> !WorkspacePathRules.isLockExpired(lock.getExpiresAt(), now))
        .map(this::toFileLockDto)
        .toList();
  }

  /**
   * 人工通过 REST 接口申请文件锁（校验团队写权限并自动解析成员 ID，FA-005）。
   *
   * @param workspaceId Workspace ID
   * @param rawPath 目标文件路径
   * @param ttlSeconds 租约时长（秒）
   * @param operatorUserId 当前用户 ID
   * @param superAdmin 是否平台超级管理员
   * @return 文件锁 DTO
   */
  @Transactional
  public FileLockDto acquireFileLockForUser(
      String workspaceId,
      String rawPath,
      Integer ttlSeconds,
      String operatorUserId,
      boolean superAdmin) {
    WorkspaceEntity workspace = requireWorkspace(workspaceId);
    String holderMemberId = requireWriteMemberId(workspace.getTeamId(), operatorUserId, superAdmin);
    return acquireFileLock(workspaceId, rawPath, holderMemberId, null, ttlSeconds);
  }

  /**
   * 人工通过 REST 接口释放文件锁（持有者或团队管理员可强制释放，FA-005）。
   *
   * @param workspaceId Workspace ID
   * @param lockId 锁 ID
   * @param operatorUserId 当前用户 ID
   * @param superAdmin 是否平台超级管理员
   * @return 释放后的文件锁 DTO
   */
  @Transactional
  public FileLockDto releaseFileLockForUser(
      String workspaceId, String lockId, String operatorUserId, boolean superAdmin) {
    WorkspaceEntity workspace = requireWorkspace(workspaceId);
    FileLockEntity lock = requireFileLock(lockId);
    if (!workspaceId.equals(lock.getWorkspaceId())) {
      throw new BizException(CommonErrorCode.COMMON_4040, "文件锁不属于当前 Workspace");
    }
    boolean admin = isTeamAdmin(workspace.getTeamId(), operatorUserId, superAdmin);
    String requesterId = resolveMemberIdOrUserId(workspace.getTeamId(), operatorUserId);
    return releaseFileLock(lockId, requesterId, admin);
  }

  @Override
  @Transactional
  public FileLockDto acquireFileLock(
      String workspaceId,
      String relPath,
      String holderMemberId,
      String activationId,
      Integer ttlSeconds) {
    WorkspaceEntity workspace = requireWorkspace(workspaceId);
    WorkspacePathRules.assertWorkspaceActive(WorkspaceStatus.fromCode(workspace.getStatus()));
    requireNonBlank(holderMemberId, "holderMemberId 不能为空");
    String path = WorkspacePathRules.normalizeFilePath(relPath);
    int ttl = WorkspacePathRules.validateLockTtl(ttlSeconds);
    LocalDateTime now = nowBeijing();
    LocalDateTime newExpiresAt = now.plusSeconds(ttl);

    FileLockEntity activeLock = findHeldLock(workspaceId, path);
    if (activeLock != null) {
      FileLockStatus status = FileLockStatus.fromCode(activeLock.getStatus());
      WorkspacePathRules.assertLockCanBeAcquired(
          status,
          activeLock.getHolderMemberId(),
          activeLock.getExpiresAt(),
          holderMemberId,
          now,
          buildLockDetailsMap(activeLock));

      if (!WorkspacePathRules.isLockExpired(activeLock.getExpiresAt(), now)) {
        // 同一持有者续期，递增 fencingToken 并延长租约
        long nextToken =
            (activeLock.getFencingToken() == null ? 0L : activeLock.getFencingToken()) + 1L;
        activeLock.setFencingToken(nextToken);
        activeLock.setExpiresAt(newExpiresAt);
        if (activationId != null && !activationId.isBlank()) {
          activeLock.setActivationId(activationId);
        }
        applyAuditOnUpdate(activeLock, holderMemberId, now);
        fileLockMapper.updateById(activeLock);
        return toFileLockDto(activeLock);
      }

      // 旧锁已过期：标记为 EXPIRED 后由新请求者接管并递增 fencingToken
      activeLock.setStatus(FileLockStatus.EXPIRED.name());
      activeLock.setReleasedAt(now);
      applyAuditOnUpdate(activeLock, holderMemberId, now);
      fileLockMapper.updateById(activeLock);

      long nextToken =
          (activeLock.getFencingToken() == null ? 0L : activeLock.getFencingToken()) + 1L;
      return insertNewLock(
          workspaceId, path, holderMemberId, activationId, nextToken, newExpiresAt);
    }

    long nextToken = findMaxFencingToken(workspaceId, path) + 1L;
    return insertNewLock(workspaceId, path, holderMemberId, activationId, nextToken, newExpiresAt);
  }

  @Override
  @Transactional
  public FileLockDto releaseFileLock(String lockId, String requesterMemberId, boolean forceAdmin) {
    FileLockEntity lock = requireFileLock(lockId);
    FileLockStatus currentStatus = FileLockStatus.fromCode(lock.getStatus());
    WorkspacePathRules.assertLockCanBeReleased(
        currentStatus, lock.getHolderMemberId(), requesterMemberId, forceAdmin);

    LocalDateTime now = nowBeijing();
    boolean forced = forceAdmin && !lock.getHolderMemberId().equals(requesterMemberId);
    lock.setStatus(forced ? FileLockStatus.FORCE_RELEASED.name() : FileLockStatus.RELEASED.name());
    lock.setReleasedAt(now);
    lock.setReleasedBy(requesterMemberId);
    applyAuditOnUpdate(lock, requesterMemberId, now);
    fileLockMapper.updateById(lock);
    return toFileLockDto(lock);
  }

  // ==================== 产物与版本管理（§10.3，FA-008、FA-009、FA-011、FA-012） ====================

  /**
   * 列出任务的产物列表（支持包含子任务产物，FA-009）。
   *
   * @param taskId 任务 ID
   * @param includeSubtasks 是否包含该根任务下所有子任务的产物
   * @param operatorUserId 当前用户 ID
   * @param superAdmin 是否平台超级管理员
   * @return 产物列表（附带最新版本详情）
   */
  public List<ArtifactDto> listTaskArtifacts(
      String taskId, boolean includeSubtasks, String operatorUserId, boolean superAdmin) {
    LambdaQueryWrapper<ArtifactEntity> wrapper = new LambdaQueryWrapper<>();
    if (includeSubtasks) {
      wrapper.and(
          w ->
              w.eq(ArtifactEntity::getTaskId, taskId)
                  .or()
                  .eq(ArtifactEntity::getRootTaskId, taskId));
    } else {
      wrapper.eq(ArtifactEntity::getTaskId, taskId);
    }
    wrapper.orderByDesc(ArtifactEntity::getCreateTime);

    List<ArtifactEntity> artifacts = artifactMapper.selectList(wrapper);
    if (!artifacts.isEmpty()) {
      requireTeamMember(artifacts.get(0).getTeamId(), operatorUserId, superAdmin);
    }
    return artifacts.stream().map(this::toArtifactDtoWithLatestVersion).toList();
  }

  @Transactional
  public PublishArtifactResultDto publishForUser(
      PublishArtifactCommand command, boolean superAdmin) {
    var ws = requireWorkspace(command.workspaceId());
    WorkspacePathRules.assertWorkspaceActive(WorkspaceStatus.fromCode(ws.getStatus()));
    requireWriteMemberId(ws.getTeamId(), command.publishedByMemberId(), superAdmin);
    if ((command.teamId() != null && !ws.getTeamId().equals(command.teamId()))
        || (ws.getTaskId() != null
            && !ws.getTaskId()
                .equals(command.rootTaskId() == null ? command.taskId() : command.rootTaskId())))
      throw new BizException(CommonErrorCode.COMMON_4000, "任务与工作区不匹配");
    if (command.artifactId() != null) {
      var target = requireArtifact(command.artifactId());
      if (!target.getTeamId().equals(ws.getTeamId())
          || !target.getTaskId().equals(command.taskId()))
        throw new BizException(CommonErrorCode.COMMON_4000, "成果与任务不匹配");
    }
    return publishArtifactVersion(command);
  }

  public Map<String, String> artifactContent(String versionId, String user, boolean superAdmin) {
    var version = requireArtifactVersion(versionId);
    var artifact = requireArtifact(version.getArtifactId());
    requireTeamMember(artifact.getTeamId(), user, superAdmin);
    WorkspacePathRules.validateFileSize(
        version.getSizeBytes(), WorkspacePathRules.MAX_PREVIEW_SIZE_BYTES);
    var bytes =
        fileStorageAdapter
            .loadContent(version.getFileServiceId())
            .orElseThrow(() -> new BizException(CommonErrorCode.COMMON_4040, "此版本的文件内容不可用"));
    if (!fileStorageAdapter.computeSha256(bytes).equals(version.getContentHash()))
      throw new BizException(CommonErrorCode.COMMON_4090, "文件内容与成果版本不一致");
    if (version.getMimeType() != null && version.getMimeType().startsWith("text/"))
      return Map.of("content", new String(bytes, StandardCharsets.UTF_8));
    return Map.of(
        "content",
        "",
        "binary",
        "data:application/octet-stream;base64,"
            + java.util.Base64.getEncoder().encodeToString(bytes));
  }

  @Override
  @Transactional
  public PublishArtifactResultDto publishArtifactVersion(PublishArtifactCommand command) {
    Objects.requireNonNull(command, "command must not be null");
    requireNonBlank(command.taskId(), "taskId 不能为空");
    requireNonBlank(command.workspaceId(), "workspaceId 不能为空");
    requireNonBlank(command.publishedByMemberId(), "publishedByMemberId 不能为空");

    WorkspaceEntity workspace = requireWorkspace(command.workspaceId());
    String normalizedSourcePath = WorkspacePathRules.normalizeFilePath(command.sourcePath());
    WorkspaceFileEntity sourceFile =
        findWorkspaceFileByPath(command.workspaceId(), normalizedSourcePath);
    if (sourceFile == null || Boolean.TRUE.equals(sourceFile.getIsDir())) {
      throw new BizException(
          TeamsErrorCode.ART_4221, "源文件不存在或不在 Workspace 内: " + normalizedSourcePath);
    }

    String teamId =
        command.teamId() != null && !command.teamId().isBlank()
            ? command.teamId()
            : workspace.getTeamId();
    String rootTaskId =
        command.rootTaskId() != null && !command.rootTaskId().isBlank()
            ? command.rootTaskId()
            : (workspace.getTaskId() != null ? workspace.getTaskId() : command.taskId());

    ArtifactEntity artifact = resolveOrCreateArtifact(command, teamId, rootTaskId);

    // 幂等键检查：同一产物重复提交相同 idempotencyKey 直接返回已有版本
    if (command.idempotencyKey() != null && !command.idempotencyKey().isBlank()) {
      ArtifactVersionEntity existingByIdem =
          artifactVersionMapper.selectOne(
              new LambdaQueryWrapper<ArtifactVersionEntity>()
                  .eq(ArtifactVersionEntity::getArtifactId, artifact.getId())
                  .eq(ArtifactVersionEntity::getIdempotencyKey, command.idempotencyKey().trim()));
      if (existingByIdem != null) {
        ArtifactVersionDto versionDto = toArtifactVersionDto(existingByIdem);
        return new PublishArtifactResultDto(toArtifactDto(artifact, versionDto), versionDto);
      }
    }

    int nextVersionNo =
        (artifact.getLatestVersionNo() == null ? 0 : artifact.getLatestVersionNo()) + 1;
    String artifactFileServiceId =
        fileStorageAdapter.publishArtifactCopy(
            sourceFile.getFileServiceId(), artifact.getId(), nextVersionNo);

    String contentHash = sourceFile.getSha256();
    if (contentHash == null || contentHash.isBlank()) {
      byte[] bytes =
          fileStorageAdapter.loadContent(sourceFile.getFileServiceId()).orElse(new byte[0]);
      contentHash = fileStorageAdapter.computeSha256(bytes);
    }

    LocalDateTime now = nowBeijing();
    ArtifactVersionEntity versionEntity = new ArtifactVersionEntity();
    versionEntity.setId(IdGenerator.nextId());
    versionEntity.setArtifactId(artifact.getId());
    versionEntity.setVersionNo(nextVersionNo);
    versionEntity.setSourcePath(normalizedSourcePath);
    versionEntity.setFileServiceId(artifactFileServiceId);
    versionEntity.setContentHash(contentHash);
    versionEntity.setSizeBytes(sourceFile.getSizeBytes() == null ? 0L : sourceFile.getSizeBytes());
    versionEntity.setMimeType(sourceFile.getMimeType());
    versionEntity.setNote(command.note());
    versionEntity.setStatus(ArtifactVersionStatus.PUBLISHED.name());
    versionEntity.setPublishedByMemberId(command.publishedByMemberId());
    versionEntity.setActivationId(command.activationId());
    versionEntity.setIdempotencyKey(
        command.idempotencyKey() == null || command.idempotencyKey().isBlank()
            ? null
            : command.idempotencyKey().trim());
    applyAuditOnCreate(versionEntity, command.publishedByMemberId());
    artifactVersionMapper.insert(versionEntity);

    artifact.setLatestVersionNo(nextVersionNo);
    applyAuditOnUpdate(artifact, command.publishedByMemberId(), now);
    artifactMapper.updateById(artifact);

    eventPublisher.publishEvent(
        ArtifactPublishedEvent.of(
            artifact.getId(),
            versionEntity.getId(),
            nextVersionNo,
            artifact.getTeamId(),
            artifact.getTaskId(),
            artifact.getRootTaskId(),
            artifact.getName(),
            normalizedSourcePath,
            artifactFileServiceId,
            contentHash,
            command.publishedByMemberId()));

    ArtifactVersionDto versionDto = toArtifactVersionDto(versionEntity);
    return new PublishArtifactResultDto(toArtifactDto(artifact, versionDto), versionDto);
  }

  /**
   * 获取产物详情（FA-009）。
   *
   * @param artifactId 产物 ID
   * @param operatorUserId 当前用户 ID
   * @param superAdmin 是否平台超级管理员
   * @return 产物详情 DTO
   */
  public ArtifactDto getArtifact(String artifactId, String operatorUserId, boolean superAdmin) {
    ArtifactEntity artifact = requireArtifact(artifactId);
    requireTeamMember(artifact.getTeamId(), operatorUserId, superAdmin);
    return toArtifactDtoWithLatestVersion(artifact);
  }

  /**
   * 修改产物描述与可见范围（支持乐观锁 {@code expectedVersion}，FA-011）。
   *
   * @param artifactId 产物 ID
   * @param description 新描述（为 {@code null} 时保持原值）
   * @param visibility 新可见范围（为 {@code null} 时保持原值）
   * @param expectedVersion 乐观锁期望版本号（可选）
   * @param operatorUserId 当前用户 ID
   * @param superAdmin 是否平台超级管理员
   * @return 更新后的产物 DTO
   */
  @Transactional
  public ArtifactDto updateArtifact(
      String artifactId,
      String description,
      String visibility,
      Integer expectedVersion,
      String operatorUserId,
      boolean superAdmin) {
    ArtifactEntity artifact = requireArtifact(artifactId);
    requireTeamMember(artifact.getTeamId(), operatorUserId, superAdmin);
    String actorMemberId = resolveMemberIdOrUserId(artifact.getTeamId(), operatorUserId);
    boolean admin = isTeamAdmin(artifact.getTeamId(), operatorUserId, superAdmin);
    if (!admin && !artifact.getCreatedByMemberId().equals(actorMemberId)) {
      throw new BizException(CommonErrorCode.COMMON_4030, "仅产物创建者或团队管理员可以修改产物属性");
    }

    int currentVersion = artifact.getVersion() == null ? 0 : artifact.getVersion();
    if (expectedVersion != null && !expectedVersion.equals(currentVersion)) {
      throw new BizException(
          CommonErrorCode.COMMON_4090, "产物版本冲突，请刷新后重试", Map.of("currentVersion", currentVersion));
    }

    if (description != null) {
      artifact.setDescription(description);
    }
    if (visibility != null && !visibility.isBlank()) {
      artifact.setVisibility(ArtifactVisibility.fromCodeOrDefault(visibility).name());
    }
    applyAuditOnUpdate(artifact, operatorUserId, nowBeijing());
    artifactMapper.updateById(artifact);
    return toArtifactDtoWithLatestVersion(artifact);
  }

  /**
   * 列出产物的全部不可变版本历史（按版本号降序，FA-009）。
   *
   * @param artifactId 产物 ID
   * @param operatorUserId 当前用户 ID
   * @param superAdmin 是否平台超级管理员
   * @return 产物版本列表
   */
  public List<ArtifactVersionDto> listArtifactVersions(
      String artifactId, String operatorUserId, boolean superAdmin) {
    ArtifactEntity artifact = requireArtifact(artifactId);
    requireTeamMember(artifact.getTeamId(), operatorUserId, superAdmin);
    List<ArtifactVersionEntity> versions =
        artifactVersionMapper.selectList(
            new LambdaQueryWrapper<ArtifactVersionEntity>()
                .eq(ArtifactVersionEntity::getArtifactId, artifactId)
                .orderByDesc(ArtifactVersionEntity::getVersionNo));
    return versions.stream().map(this::toArtifactVersionDto).toList();
  }

  /**
   * 获取产物版本短期下载地址（FA-012）。
   *
   * @param versionId 产物版本 ID
   * @param operatorUserId 当前用户 ID
   * @param superAdmin 是否平台超级管理员
   * @return 预签名下载地址 DTO
   */
  public FileDownloadUrlDto getArtifactVersionDownloadUrl(
      String versionId, String operatorUserId, boolean superAdmin) {
    ArtifactVersionEntity version = requireArtifactVersion(versionId);
    ArtifactEntity artifact = requireArtifact(version.getArtifactId());
    requireTeamMember(artifact.getTeamId(), operatorUserId, superAdmin);

    String downloadName =
        version.getSourcePath() != null && !version.getSourcePath().isBlank()
            ? WorkspacePathRules.extractFileName(version.getSourcePath())
            : artifact.getName() + "-v" + version.getVersionNo();
    FileStorageAdapter.PresignedDownloadResult presigned =
        fileStorageAdapter.generateDownloadUrl(
            version.getFileServiceId(),
            downloadName,
            WorkspacePathRules.DEFAULT_PRESIGNED_TTL_SECONDS);
    return new FileDownloadUrlDto(
        version.getId(), downloadName, presigned.downloadUrl(), presigned.expiresIn());
  }

  @Override
  @Transactional
  public ArtifactVersionDto markArtifactVersionAcceptance(
      String versionId, boolean accepted, String operatorId) {
    ArtifactVersionEntity version = requireArtifactVersion(versionId);
    ArtifactVersionStatus currentStatus = ArtifactVersionStatus.fromCode(version.getStatus());
    ArtifactVersionCommand command =
        accepted ? ArtifactVersionCommand.ACCEPT : ArtifactVersionCommand.REJECT;
    ArtifactVersionStatus nextStatus = currentStatus.transition(command);

    version.setStatus(nextStatus.name());
    applyAuditOnUpdate(version, operatorId, nowBeijing());
    artifactVersionMapper.updateById(version);
    return toArtifactVersionDto(version);
  }

  @Override
  public Optional<ArtifactVersionDto> getArtifactVersion(String versionId) {
    if (versionId == null || versionId.isBlank()) {
      return Optional.empty();
    }
    ArtifactVersionEntity entity = artifactVersionMapper.selectById(versionId);
    return entity == null ? Optional.empty() : Optional.of(toArtifactVersionDto(entity));
  }

  // ==================== 内部辅助方法 ====================

  private ArtifactEntity resolveOrCreateArtifact(
      PublishArtifactCommand command, String teamId, String rootTaskId) {
    if (command.artifactId() != null && !command.artifactId().isBlank()) {
      return requireArtifact(command.artifactId());
    }
    String artifactName =
        command.artifactName() != null && !command.artifactName().isBlank()
            ? command.artifactName().trim()
            : WorkspacePathRules.extractFileName(
                WorkspacePathRules.normalizeFilePath(command.sourcePath()));
    ArtifactEntity existing =
        artifactMapper.selectOne(
            new LambdaQueryWrapper<ArtifactEntity>()
                .eq(ArtifactEntity::getTaskId, command.taskId())
                .eq(ArtifactEntity::getName, artifactName));
    if (existing != null) {
      return existing;
    }

    ArtifactEntity created = new ArtifactEntity();
    created.setId(IdGenerator.nextId());
    created.setTeamId(teamId);
    created.setTaskId(command.taskId());
    created.setRootTaskId(rootTaskId);
    created.setName(artifactName);
    created.setDescription(command.description());
    created.setVisibility(ArtifactVisibility.fromCodeOrDefault(command.visibility()).name());
    created.setLatestVersionNo(0);
    created.setCreatedByMemberId(command.publishedByMemberId());
    created.setVersion(0);
    applyAuditOnCreate(created, command.publishedByMemberId());
    artifactMapper.insert(created);
    return created;
  }

  private FileLockDto insertNewLock(
      String workspaceId,
      String path,
      String holderMemberId,
      String activationId,
      long fencingToken,
      LocalDateTime expiresAt) {
    FileLockEntity entity = new FileLockEntity();
    entity.setId(IdGenerator.nextId());
    entity.setWorkspaceId(workspaceId);
    entity.setRelPath(path);
    entity.setHolderMemberId(holderMemberId);
    entity.setActivationId(activationId);
    entity.setFencingToken(fencingToken);
    entity.setExpiresAt(expiresAt);
    entity.setStatus(FileLockStatus.HELD.name());
    applyAuditOnCreate(entity, holderMemberId);
    fileLockMapper.insert(entity);
    return toFileLockDto(entity);
  }

  private long findMaxFencingToken(String workspaceId, String relPath) {
    List<FileLockEntity> history =
        fileLockMapper.selectList(
            new LambdaQueryWrapper<FileLockEntity>()
                .eq(FileLockEntity::getWorkspaceId, workspaceId)
                .eq(FileLockEntity::getRelPath, relPath));
    return history.stream()
        .map(FileLockEntity::getFencingToken)
        .filter(Objects::nonNull)
        .mapToLong(Long::longValue)
        .max()
        .orElse(0L);
  }

  private FileLockEntity findHeldLock(String workspaceId, String relPath) {
    return fileLockMapper.selectOne(
        new LambdaQueryWrapper<FileLockEntity>()
            .eq(FileLockEntity::getWorkspaceId, workspaceId)
            .eq(FileLockEntity::getRelPath, relPath)
            .eq(FileLockEntity::getStatus, FileLockStatus.HELD.name()));
  }

  private void assertPathNotLockedByOther(
      String workspaceId, String relPath, String actorMemberId) {
    FileLockEntity activeLock = findHeldLock(workspaceId, relPath);
    if (activeLock != null) {
      WorkspacePathRules.assertNotLockedByOther(
          FileLockStatus.fromCode(activeLock.getStatus()),
          activeLock.getHolderMemberId(),
          activeLock.getExpiresAt(),
          actorMemberId,
          nowBeijing(),
          buildLockDetailsMap(activeLock));
    }
  }

  private Map<String, FileLockDto> loadActiveLocksByPath(String workspaceId, LocalDateTime now) {
    List<FileLockEntity> locks =
        fileLockMapper.selectList(
            new LambdaQueryWrapper<FileLockEntity>()
                .eq(FileLockEntity::getWorkspaceId, workspaceId)
                .eq(FileLockEntity::getStatus, FileLockStatus.HELD.name()));
    Map<String, FileLockDto> map = new HashMap<>();
    for (FileLockEntity lock : locks) {
      if (!WorkspacePathRules.isLockExpired(lock.getExpiresAt(), now)) {
        map.put(lock.getRelPath(), toFileLockDto(lock));
      }
    }
    return map;
  }

  private WorkspaceEntity requireWorkspace(String workspaceId) {
    WorkspaceEntity workspace = workspaceMapper.selectById(workspaceId);
    if (workspace == null) {
      throw new BizException(CommonErrorCode.COMMON_4040, "Workspace 不存在: " + workspaceId);
    }
    return workspace;
  }

  private WorkspaceFileEntity requireFile(String fileId) {
    WorkspaceFileEntity file = workspaceFileMapper.selectById(fileId);
    if (file == null) {
      throw new BizException(CommonErrorCode.COMMON_4040, "文件不存在: " + fileId);
    }
    return file;
  }

  private WorkspaceFileEntity requireWorkspaceFile(String workspaceId, String relPath) {
    WorkspaceFileEntity file = findWorkspaceFileByPath(workspaceId, relPath);
    if (file == null) {
      throw new BizException(CommonErrorCode.COMMON_4040, "Workspace 文件不存在: " + relPath);
    }
    return file;
  }

  private WorkspaceFileEntity findWorkspaceFileByPath(String workspaceId, String relPath) {
    return workspaceFileMapper.selectOne(
        new LambdaQueryWrapper<WorkspaceFileEntity>()
            .eq(WorkspaceFileEntity::getWorkspaceId, workspaceId)
            .eq(WorkspaceFileEntity::getRelPath, relPath));
  }

  private FileLockEntity requireFileLock(String lockId) {
    FileLockEntity lock = fileLockMapper.selectById(lockId);
    if (lock == null) {
      throw new BizException(CommonErrorCode.COMMON_4040, "文件锁不存在: " + lockId);
    }
    return lock;
  }

  private ArtifactEntity requireArtifact(String artifactId) {
    ArtifactEntity artifact = artifactMapper.selectById(artifactId);
    if (artifact == null) {
      throw new BizException(CommonErrorCode.COMMON_4040, "产物不存在: " + artifactId);
    }
    return artifact;
  }

  private ArtifactVersionEntity requireArtifactVersion(String versionId) {
    ArtifactVersionEntity version = artifactVersionMapper.selectById(versionId);
    if (version == null) {
      throw new BizException(CommonErrorCode.COMMON_4040, "产物版本不存在: " + versionId);
    }
    return version;
  }

  private void requireTeamMember(String teamId, String userId, boolean superAdmin) {
    if (superAdmin) {
      return;
    }
    if (!orgFacade.isTeamMember(teamId, userId)) {
      throw new BizException(CommonErrorCode.COMMON_4030, "当前用户不是该团队有效成员");
    }
  }

  private boolean canWriteWorkspace(String teamId, String userId, boolean superAdmin) {
    if (superAdmin) {
      return true;
    }
    return orgFacade
        .findHumanMember(teamId, userId)
        .map(m -> !ROLE_OBSERVER.equalsIgnoreCase(m.teamRole()))
        .orElse(false);
  }

  private String requireWriteMemberId(String teamId, String userId, boolean superAdmin) {
    Optional<TeamMemberDto> memberOpt = orgFacade.findHumanMember(teamId, userId);
    if (memberOpt.isPresent()) {
      TeamMemberDto member = memberOpt.get();
      if (!superAdmin && ROLE_OBSERVER.equalsIgnoreCase(member.teamRole())) {
        throw new BizException(TeamsErrorCode.WSP_4031, "只读观察者对该路径没有写权限");
      }
      return member.id();
    }
    if (superAdmin) {
      return userId;
    }
    throw new BizException(TeamsErrorCode.WSP_4031, "对该路径没有写权限");
  }

  private boolean isTeamAdmin(String teamId, String userId, boolean superAdmin) {
    if (superAdmin) {
      return true;
    }
    return orgFacade
        .findHumanMember(teamId, userId)
        .map(
            m ->
                ROLE_OWNER.equalsIgnoreCase(m.teamRole())
                    || ROLE_ADMIN.equalsIgnoreCase(m.teamRole()))
        .orElse(false);
  }

  private String resolveMemberIdOrUserId(String teamId, String userId) {
    return orgFacade.findHumanMember(teamId, userId).map(TeamMemberDto::id).orElse(userId);
  }

  private void markFileFailed(WorkspaceFileEntity entity, String operatorId) {
    entity.setStatus(FileStatus.FAILED.name());
    applyAuditOnUpdate(entity, operatorId, nowBeijing());
    workspaceFileMapper.updateById(entity);
  }

  private Map<String, Object> buildLockDetailsMap(FileLockEntity lock) {
    Map<String, Object> details = new LinkedHashMap<>();
    details.put("lockId", lock.getId());
    details.put("holderMemberId", lock.getHolderMemberId());
    details.put("fencingToken", lock.getFencingToken());
    details.put("expiresAt", lock.getExpiresAt());
    return details;
  }

  private ArtifactDto toArtifactDtoWithLatestVersion(ArtifactEntity artifact) {
    ArtifactVersionDto latest = null;
    if (artifact.getLatestVersionNo() != null && artifact.getLatestVersionNo() > 0) {
      ArtifactVersionEntity versionEntity =
          artifactVersionMapper.selectOne(
              new LambdaQueryWrapper<ArtifactVersionEntity>()
                  .eq(ArtifactVersionEntity::getArtifactId, artifact.getId())
                  .eq(ArtifactVersionEntity::getVersionNo, artifact.getLatestVersionNo()));
      if (versionEntity != null) {
        latest = toArtifactVersionDto(versionEntity);
      }
    }
    return toArtifactDto(artifact, latest);
  }

  private WorkspaceDto toWorkspaceDto(WorkspaceEntity entity) {
    return new WorkspaceDto(
        entity.getId(),
        entity.getType(),
        entity.getTeamId(),
        entity.getTaskId(),
        entity.getRootPath(),
        entity.getStatus(),
        entity.getArchivedAt(),
        entity.getCreateTime());
  }

  private WorkspaceFileDto toWorkspaceFileDto(WorkspaceFileEntity entity) {
    return new WorkspaceFileDto(
        entity.getId(),
        entity.getWorkspaceId(),
        entity.getRelPath(),
        Boolean.TRUE.equals(entity.getIsDir()),
        entity.getFileServiceId(),
        entity.getName(),
        entity.getSizeBytes() == null ? 0L : entity.getSizeBytes(),
        entity.getMimeType(),
        entity.getSha256(),
        entity.getScopeType(),
        entity.getScopeId(),
        entity.getStatus(),
        entity.getCreateBy(),
        entity.getCreateTime(),
        entity.getUpdateTime());
  }

  private FileLockDto toFileLockDto(FileLockEntity entity) {
    return new FileLockDto(
        entity.getId(),
        entity.getWorkspaceId(),
        entity.getRelPath(),
        entity.getHolderMemberId(),
        entity.getActivationId(),
        entity.getFencingToken() == null ? 0L : entity.getFencingToken(),
        entity.getExpiresAt(),
        entity.getStatus(),
        entity.getReleasedAt(),
        entity.getReleasedBy(),
        entity.getCreateTime());
  }

  private ArtifactDto toArtifactDto(ArtifactEntity entity, ArtifactVersionDto latestVersion) {
    return new ArtifactDto(
        entity.getId(),
        entity.getTeamId(),
        entity.getTaskId(),
        entity.getRootTaskId(),
        entity.getName(),
        entity.getDescription(),
        entity.getVisibility(),
        entity.getLatestVersionNo() == null ? 0 : entity.getLatestVersionNo(),
        latestVersion,
        entity.getCreatedByMemberId(),
        entity.getCreateTime(),
        entity.getVersion());
  }

  private ArtifactVersionDto toArtifactVersionDto(ArtifactVersionEntity entity) {
    return new ArtifactVersionDto(
        entity.getId(),
        entity.getArtifactId(),
        entity.getVersionNo() == null ? 0 : entity.getVersionNo(),
        entity.getSourcePath(),
        entity.getFileServiceId(),
        entity.getContentHash(),
        entity.getSizeBytes() == null ? 0L : entity.getSizeBytes(),
        entity.getMimeType(),
        entity.getNote(),
        entity.getStatus(),
        entity.getPublishedByMemberId(),
        entity.getActivationId(),
        entity.getCreateTime());
  }

  private LocalDateTime nowBeijing() {
    return LocalDateTime.now(clock);
  }

  private void applyAuditOnCreate(
      com.cimi.teams.platform.data.entity.BaseEntity entity, String operatorId) {
    LocalDateTime now = nowBeijing();
    String actor = operatorId == null || operatorId.isBlank() ? SYSTEM_ACTOR : operatorId;
    entity.setIsDelete(0);
    entity.setCreateBy(actor);
    entity.setCreateTime(now);
    entity.setUpdateBy(actor);
    entity.setUpdateTime(now);
  }

  private void applyAuditOnUpdate(
      com.cimi.teams.platform.data.entity.BaseEntity entity, String operatorId, LocalDateTime now) {
    String actor = operatorId == null || operatorId.isBlank() ? SYSTEM_ACTOR : operatorId;
    entity.setUpdateBy(actor);
    entity.setUpdateTime(now);
  }

  private static void requireNonBlank(String value, String message) {
    if (value == null || value.isBlank()) {
      throw new BizException(CommonErrorCode.COMMON_4000, message);
    }
  }

  @Override
  public boolean belongsToRoot(String versionId, String rootId) {
    var version = artifactVersionMapper.selectById(versionId);
    if (version == null) return false;
    var artifact = artifactMapper.selectById(version.getArtifactId());
    return artifact != null && rootId.equals(artifact.getRootTaskId());
  }

  @Override
  public Optional<ArtifactRef> artifactRef(String id) {
    return Optional.ofNullable(artifactMapper.selectById(id))
        .map(a -> new ArtifactRef(a.getTeamId(), a.getTaskId(), a.getName(), a.getVisibility()));
  }
}
