package com.cimi.teams.org.api;

import java.time.LocalDateTime;

/**
 * 团队不可变配置版本 DTO（R30：无 {@code status} 字段，以 {@code confirmedAt} 非空表示已确认）。
 *
 * @param id 版本 ID
 * @param teamId 团队 ID
 * @param versionNo 版本号（从 1 递增）
 * @param snapshot 完整配置快照 JSON
 * @param remark 版本说明
 * @param confirmedBy 确认人用户 ID
 * @param confirmedAt 确认时间（非空即已确认）
 * @param confirmed 是否已确认
 */
public record TeamVersionDto(
    String id,
    String teamId,
    int versionNo,
    String snapshot,
    String remark,
    String confirmedBy,
    LocalDateTime confirmedAt,
    boolean confirmed) {}
