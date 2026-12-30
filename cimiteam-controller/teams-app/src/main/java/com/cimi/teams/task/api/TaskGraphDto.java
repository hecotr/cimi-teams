package com.cimi.teams.task.api;

import java.util.List;

/**
 * 任务图 DTO（包含根任务下全部节点与依赖边，TW-021）。
 *
 * @param rootTaskId 根任务 ID
 * @param tasks 任务节点列表
 * @param dependencies 依赖边列表
 */
public record TaskGraphDto(
    String rootTaskId, List<TaskDto> tasks, List<TaskDependencyDto> dependencies) {}
