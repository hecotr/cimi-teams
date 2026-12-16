package com.cimi.teams.task.api;

import java.time.LocalDateTime;

/**
 * 任务依赖边 DTO（{@code upstreamTaskId -> downstreamTaskId}）。
 *
 * @param id 依赖记录 ID
 * @param rootId 所属根任务 ID
 * @param upstreamTaskId 前置任务 ID
 * @param downstreamTaskId 后置任务 ID
 * @param createTime 创建时间
 */
public record TaskDependencyDto(
    String id,
    String rootId,
    String upstreamTaskId,
    String downstreamTaskId,
    LocalDateTime createTime) {}
