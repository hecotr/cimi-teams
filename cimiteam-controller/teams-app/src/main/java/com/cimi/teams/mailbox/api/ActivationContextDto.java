package com.cimi.teams.mailbox.api;

import com.cimi.teams.context.api.ContextSummaryDto;
import com.cimi.teams.im.api.MessageDto;
import com.cimi.teams.org.api.TeamMemberDto;
import com.cimi.teams.task.api.TaskDto;
import java.util.List;

/**
 * Activation 执行上下文结构化事实包 DTO（对应 gRPC {@code ContextService.GetActivationContext}）。
 *
 * @param bootstrap 是否为新会话或重建会话的首次 Turn（注入 L1）
 * @param teamId 所属团队 ID
 * @param teamName 团队名称
 * @param conversationId 会话 ID
 * @param responseMode 响应模式
 * @param instructionsMarkdown 协作定义中的自然语言规范
 * @param availableMcpTools 本次授权裁剪后的可用 MCP 工具名列表
 * @param member 当前成员信息
 * @param teammates 团队其他成员名录
 * @param task 当前关联任务（可为空）
 * @param deltaMessages 自 {@code consumed_seq} 之后的增量可见消息列表
 * @param triggers 触发本次唤醒的待办条目列表
 * @param latestSummary 最近分段摘要（可为空）
 * @param consumedSeqAfter 本次注入后的消费游标
 * @param previousTurnInterrupted 上一轮是否因宕机或取消中断
 */
public record ActivationContextDto(
    boolean bootstrap,
    String teamId,
    String teamName,
    String conversationId,
    String responseMode,
    String instructionsMarkdown,
    List<String> availableMcpTools,
    TeamMemberDto member,
    List<TeamMemberDto> teammates,
    TaskDto task,
    List<MessageDto> deltaMessages,
    List<MailboxItemDto> triggers,
    ContextSummaryDto latestSummary,
    long consumedSeqAfter,
    boolean previousTurnInterrupted) {}
