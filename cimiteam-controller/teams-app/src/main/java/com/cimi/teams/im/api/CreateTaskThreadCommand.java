package com.cimi.teams.im.api;

import java.util.List;

/**
 * 创建任务会话（{@code TASK_THREAD}）命令（IM-002）。
 *
 * @param teamId 所属团队 ID
 * @param teamSessionId 绑定的 Team Session ID
 * @param name 任务会话名称
 * @param description 任务会话描述
 * @param memberIds 初始成员 ID 列表（为空时自动拉入团队全部活跃成员）
 * @param operatorUserId 操作人用户 ID
 */
public record CreateTaskThreadCommand(
    String teamId,
    String teamSessionId,
    String name,
    String description,
    List<String> memberIds,
    String operatorUserId) {}
