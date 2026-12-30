package com.cimi.teams.platform.core.error;

import java.util.Optional;

/**
 * Cimi Teams 业务域分段错误码枚举。
 *
 * <p>完整覆盖 {@code phase1-api.md §20} 中的全部业务模块错误码，涵盖认证（{@code AUTH_*}）、项目（{@code PRJ_*}）、 团队（{@code
 * TEAM_*}）、会话消息（{@code IM_*}）、任务（{@code TASK_*}）、决策（{@code DEC_*}）、待办（{@code TODO_*}）、文件（{@code
 * FILE_*}）、工作空间（{@code WSP_*}）、产物（{@code ART_*}）、邮箱租约（{@code MB_*}）、 MCP 凭证（{@code
 * MCP_*}）、防护规则（{@code GUARD_*}）与 WebSocket（{@code WS_*}）。
 */
public enum TeamsErrorCode implements ErrorCode {

  // ---- 认证与用户 (AUTH) ----
  /** SSO 授权码无效。 */
  AUTH_4011(401, "SSO 授权码无效"),
  /** 刷新令牌无效或已吊销。 */
  AUTH_4012(401, "刷新令牌无效或已吊销"),
  /** 用户已停用。 */
  AUTH_4031(403, "用户已停用"),

  // ---- 项目 (PRJ) ----
  /** 项目下仍有启用中的团队，不能归档。 */
  PRJ_4221(422, "项目下仍有启用中的团队，不能归档"),
  /** 用户不是项目成员，不能加入团队。 */
  PRJ_4222(422, "用户不是项目成员，不能加入团队"),

  // ---- 团队与成员 (TEAM) ----
  /** 团队配置校验未通过。 */
  TEAM_4221(422, "团队配置校验未通过"),
  /** 团队不是 ENABLED 状态，不能创建任务。 */
  TEAM_4222(422, "团队不是 ENABLED 状态，不能创建任务"),
  /** 团队运行过任务，不能删除。 */
  TEAM_4223(422, "团队运行过任务，不能删除"),
  /** 团队有进行中的任务，不能归档。 */
  TEAM_4224(422, "团队有进行中的任务，不能归档"),
  /** Agent 定义已停用。 */
  TEAM_4225(422, "Agent 定义已停用"),
  /** 成员显示名重复或用户已在团队中。 */
  TEAM_4091(409, "成员显示名重复或用户已在团队中"),

  // ---- 会话与消息 (IM) ----
  /** 不是会话成员。 */
  IM_4031(403, "不是会话成员"),
  /** 会话已归档，不能发言。 */
  IM_4032(403, "会话已归档，不能发言"),
  /** 超过撤回时间窗口。 */
  IM_4221(422, "超过撤回时间窗口"),
  /** 消息内容超长或为空。 */
  IM_4222(422, "消息内容超长或为空"),
  /** mention 的成员不在会话中。 */
  IM_4223(422, "提及的成员不在会话中"),

  // ---- 任务 (TASK) ----
  /** 当前状态不允许该操作，{@code details.status}、{@code details.allowedActions}。 */
  TASK_4220(422, "当前状态不允许该操作"),
  /** 依赖会形成环，{@code details.cycle} 给出环路。 */
  TASK_4221(422, "依赖会形成环"),
  /** 前置依赖未完成，不能开始。 */
  TASK_4222(422, "前置依赖未完成，不能开始"),
  /** 任务已开始或存在下游依赖，不能删除。 */
  TASK_4223(422, "任务已开始或存在下游依赖，不能删除"),
  /** 提交成果时未绑定产物版本（MANUAL 模式）。 */
  TASK_4224(422, "提交成果时未绑定产物版本"),
  /** 协作策略不允许该操作。 */
  TASK_4225(422, "协作策略不允许该操作"),
  /** 任务已被其他成员认领。 */
  TASK_4091(409, "任务已被其他成员认领"),

  // ---- 决策记录 (DEC) ----
  /** 决策/共识条目已被真人确认锁定（{@code humanVerified=true}），Agent 禁止覆写。 */
  DEC_4221(422, "决策或共识条目已被真人确认锁定，Agent 禁止覆写"),

  // ---- 待办、审批与验收 (TODO) ----
  /** 待办已被处理，{@code details.decision}。 */
  TODO_4091(409, "待办已被处理"),
  /** 待办已作废或已过期（含关联 Activation 终态自动作废）。 */
  TODO_4221(422, "待办已作废或已过期"),
  /** 决定取值与待办类型不匹配。 */
  TODO_4222(422, "决定取值与待办类型不匹配"),

  // ---- 文件 (FILE) ----
  /** 文件超过大小限制。 */
  FILE_4221(422, "文件超过大小限制"),
  /** 上传校验失败（大小或哈希不一致）。 */
  FILE_4222(422, "上传校验失败"),

  // ---- Workspace (WSP) ----
  /** 文件被他人锁定，{@code details.lock}。 */
  WSP_4231(423, "文件被他人锁定"),
  /** 对该路径没有写权限。 */
  WSP_4031(403, "对该路径没有写权限"),

  // ---- 产物 (ART) ----
  /** 源文件不存在或不在 Workspace 内。 */
  ART_4221(422, "源文件不存在或不在 Workspace 内"),

  // ---- Mailbox 与租约 (MB) ----
  /** fencing token 过期（租约已失效）。 */
  MB_4091(409, "fencing token 过期，租约已失效"),
  /** 成员会话已有有效租约。 */
  MB_4092(409, "成员会话已有有效租约"),
  /** 成员或成员会话已暂停或隔离。 */
  MB_4221(422, "成员或成员会话已暂停或隔离"),
  /** 团队并发执行数达到上限（对应 gRPC {@code RESOURCE_EXHAUSTED}）。 */
  MB_4291(429, "团队并发执行数达到上限"),

  // ---- Agent MCP (MCP) ----
  /** MCP 凭证无效、持有者不匹配，或当前没有进行中的 Activation。 */
  MCP_4031(403, "MCP 凭证无效、持有者不匹配或当前没有进行中的 Activation"),

  // ---- 防护规则 (GUARD) ----
  /** 触发防护规则（链深度、往返、轮次上限），{@code details.rule}。 */
  GUARD_4291(429, "触发防护规则"),

  // ---- WebSocket (WS) ----
  /** WebSocket 票据无效（WS 帧中使用）。 */
  WS_4011(401, "WebSocket 票据无效");

  private final int httpStatus;
  private final String defaultMessage;

  TeamsErrorCode(int httpStatus, String defaultMessage) {
    this.httpStatus = httpStatus;
    this.defaultMessage = defaultMessage;
  }

  @Override
  public String code() {
    return name();
  }

  @Override
  public int httpStatus() {
    return httpStatus;
  }

  @Override
  public String defaultMessage() {
    return defaultMessage;
  }

  /**
   * 根据错误码名称查找对应的枚举项。
   *
   * @param code 错误码字符串
   * @return 匹配的枚举项，不存在时返回 {@link Optional#empty()}
   */
  public static Optional<TeamsErrorCode> fromCode(String code) {
    if (code == null || code.isBlank()) {
      return Optional.empty();
    }
    for (TeamsErrorCode value : values()) {
      if (value.name().equals(code)) {
        return Optional.of(value);
      }
    }
    return Optional.empty();
  }
}
