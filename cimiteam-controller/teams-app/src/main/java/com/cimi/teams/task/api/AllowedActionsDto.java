package com.cimi.teams.task.api;

import java.util.List;

/**
 * 当前状态下任务可执行动作列表 DTO（供前端控制按钮展示）。
 *
 * @param taskId 任务 ID
 * @param status 当前状态
 * @param allowedActions 允许执行的状态机命令名称列表
 */
public record AllowedActionsDto(String taskId, String status, List<String> allowedActions) {}
