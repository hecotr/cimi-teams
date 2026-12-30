package com.cimi.teams.project.api;

import java.time.LocalDateTime;

/**
 * 项目摘要与详情视图 DTO。
 *
 * @param id 项目 ID（32 位无横线 UUID）
 * @param code 项目编码
 * @param name 项目名称
 * @param description 项目描述
 * @param ownerUserId 项目负责人用户 ID
 * @param status 项目状态（{@code ACTIVE} / {@code ARCHIVED}）
 * @param myRole 当前查询用户在该项目中的角色（无用户上下文时可为 {@code null}）
 * @param teamCount 项目下的团队总数
 * @param archivedAt 归档时间（未归档时为 {@code null}）
 * @param externalRef 外部系统引用（二期预留）
 * @param createdAt 创建时间（北京时间）
 * @param updatedAt 更新时间（北京时间）
 * @param discoverable 是否开放组织内发现与申请
 * @param version 乐观锁版本号
 */
public record ProjectSummaryDto(
    String id,
    String code,
    String name,
    String description,
    String ownerUserId,
    String status,
    String myRole,
    long teamCount,
    LocalDateTime archivedAt,
    String externalRef,
    LocalDateTime createdAt,
    LocalDateTime updatedAt,
    Integer version,
    boolean discoverable) {
  public ProjectSummaryDto(
      String id,
      String code,
      String name,
      String description,
      String ownerUserId,
      String status,
      String myRole,
      long teamCount,
      LocalDateTime archivedAt,
      String externalRef,
      LocalDateTime createdAt,
      LocalDateTime updatedAt,
      Integer version) {
    this(
        id,
        code,
        name,
        description,
        ownerUserId,
        status,
        myRole,
        teamCount,
        archivedAt,
        externalRef,
        createdAt,
        updatedAt,
        version,
        false);
  }
}
