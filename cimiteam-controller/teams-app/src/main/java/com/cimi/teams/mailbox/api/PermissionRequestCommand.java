package com.cimi.teams.mailbox.api;

import java.util.List;

/**
 * 工具权限请求命令（对应 gRPC {@code PermissionService.RequestPermission}，R18 / R21）。
 *
 * @param activationId Activation ID
 * @param fencingToken fencing token
 * @param toolCallId 工具调用 ID
 * @param toolKind 工具类型
 * @param title 工具调用标题
 * @param argsDigest 脱敏参数摘要
 * @param offeredOptions 提供给审批人的选项列表
 * @param rulePatternHint 建议写入会话规则的匹配模式提示（R21）
 */
public record PermissionRequestCommand(
    String activationId,
    long fencingToken,
    String toolCallId,
    String toolKind,
    String title,
    String argsDigest,
    List<String> offeredOptions,
    String rulePatternHint) {}
