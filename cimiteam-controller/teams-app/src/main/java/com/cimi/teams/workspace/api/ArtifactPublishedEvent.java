package com.cimi.teams.workspace.api;

import com.cimi.teams.platform.core.event.DomainEvent;
import com.cimi.teams.platform.core.id.IdGenerator;
import java.time.Instant;
import java.util.Objects;

/**
 * 产物版本发布领域事件（{@code artifact.published}）。
 *
 * <p>当通过 {@link WorkspaceFacade#publishArtifactVersion(PublishArtifactCommand)} 成功发布新版本产物时发布， 供
 * {@code task}、{@code context}、{@code event}、{@code notification} 等下游模块异步消费。
 *
 * @param eventId 事件唯一 ID
 * @param artifactId 产物 ID
 * @param artifactVersionId 产物版本 ID
 * @param versionNo 版本号（从 1 递增）
 * @param teamId 所属团队 ID
 * @param taskId 所属任务 ID
 * @param rootTaskId 所属根任务 ID
 * @param artifactName 产物名称
 * @param sourcePath 来源 Workspace 相对路径
 * @param fileServiceId 文件管理服务引用 ID
 * @param contentHash 内容 SHA-256 哈希
 * @param publishedByMemberId 发布者成员 ID
 * @param occurredAt 事件发生时间（UTC）
 */
public record ArtifactPublishedEvent(
    String eventId,
    String artifactId,
    String artifactVersionId,
    int versionNo,
    String teamId,
    String taskId,
    String rootTaskId,
    String artifactName,
    String sourcePath,
    String fileServiceId,
    String contentHash,
    String publishedByMemberId,
    Instant occurredAt)
    implements DomainEvent {

  /** 领域事件类型常量（对齐 {@code backend-java-imple.md §6.1}）。 */
  public static final String EVENT_TYPE = "artifact.published";

  /** 紧凑构造器：校验关键字段非空。 */
  public ArtifactPublishedEvent {
    Objects.requireNonNull(eventId, "eventId must not be null");
    Objects.requireNonNull(artifactId, "artifactId must not be null");
    Objects.requireNonNull(artifactVersionId, "artifactVersionId must not be null");
    Objects.requireNonNull(occurredAt, "occurredAt must not be null");
  }

  /**
   * 构造新的产物版本发布领域事件。
   *
   * @param artifactId 产物 ID
   * @param artifactVersionId 产物版本 ID
   * @param versionNo 版本号
   * @param teamId 所属团队 ID
   * @param taskId 所属任务 ID
   * @param rootTaskId 所属根任务 ID
   * @param artifactName 产物名称
   * @param sourcePath 来源路径
   * @param fileServiceId 文件服务引用 ID
   * @param contentHash 内容 SHA-256
   * @param publishedByMemberId 发布者成员 ID
   * @return 领域事件实例
   */
  public static ArtifactPublishedEvent of(
      String artifactId,
      String artifactVersionId,
      int versionNo,
      String teamId,
      String taskId,
      String rootTaskId,
      String artifactName,
      String sourcePath,
      String fileServiceId,
      String contentHash,
      String publishedByMemberId) {
    return new ArtifactPublishedEvent(
        IdGenerator.nextId(),
        artifactId,
        artifactVersionId,
        versionNo,
        teamId,
        taskId,
        rootTaskId,
        artifactName,
        sourcePath,
        fileServiceId,
        contentHash,
        publishedByMemberId,
        Instant.now());
  }

  @Override
  public String eventType() {
    return EVENT_TYPE;
  }

  @Override
  public String aggregateId() {
    return artifactId;
  }
}
