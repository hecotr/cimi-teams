package com.cimi.teams.im.api;

import java.util.List;

/**
 * 创建团队群组（{@code TEAM_CHANNEL}）命令。
 *
 * @param teamId 所属团队 ID
 * @param teamSessionId 关联协作会话 ID（为空时自动生成）
 * @param name 群组名称
 * @param description 群组描述
 * @param defaultChannel 是否为团队默认群组
 * @param historyVisibility 历史可见性（为空时默认 {@code ALL}）
 * @param memberIds 初始加入的团队成员 ID 列表（默认群组为空时自动拉入全部活跃成员）
 * @param operatorUserId 操作人用户 ID
 */
public record CreateTeamChannelCommand(
    String teamId,
    String teamSessionId,
    String name,
    String description,
    boolean defaultChannel,
    String historyVisibility,
    List<String> memberIds,
    String operatorUserId) {}
