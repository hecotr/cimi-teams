package com.cimi.teams.approval.api;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 人工验收记录 DTO（{@code phase1-api.md §1 AcceptanceRecord}，TD-033 ~ TD-037）。
 *
 * @param id 验收记录主键 ID
 * @param teamId 所属团队 ID
 * @param taskId 所属任务 ID
 * @param round 返工轮次
 * @param purpose 验收目的（默认 {@code DELIVERY}）
 * @param method 验收方式（{@code SELF} / {@code MANUAL}）
 * @param artifactVersionId 绑定的主产物版本 ID
 * @param artifactVersionIds 绑定的全部产物版本 ID 列表
 * @param inputHash 产物版本输入哈希（TD-034 / TD-035）
 * @param submittedByMemberId 提交者成员 ID
 * @param submitNote 提交说明
 * @param status 验收状态（{@code PENDING} / {@code PASSED} / {@code REJECTED} / {@code SUPERSEDED}）
 * @param reason 驳回原因或验收说明
 * @param reworkTarget 驳回返工目标说明
 * @param decidedBy 验收人用户 ID
 * @param decidedAt 验收决定时间（北京时间）
 * @param todoId 关联的人工验收待办 ID
 * @param version 乐观锁版本号
 * @param createTime 创建时间（北京时间）
 */
public record AcceptanceRecordDto(
    String id,
    String teamId,
    String taskId,
    int round,
    String purpose,
    String method,
    String artifactVersionId,
    List<String> artifactVersionIds,
    String inputHash,
    String submittedByMemberId,
    String submitNote,
    String status,
    String reason,
    String reworkTarget,
    String decidedBy,
    LocalDateTime decidedAt,
    String todoId,
    Integer version,
    LocalDateTime createTime) {}
