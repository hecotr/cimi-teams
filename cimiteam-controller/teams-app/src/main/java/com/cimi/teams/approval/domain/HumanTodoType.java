package com.cimi.teams.approval.domain;

import com.cimi.teams.platform.core.error.BizException;
import com.cimi.teams.platform.core.error.CommonErrorCode;
import java.util.Locale;

/**
 * 真人待办类型枚举（{@code phase1-db-schema.md §12.1}，TD-001）。
 *
 * <p>同时兼容外部接口别名（{@code TOOL_PERMISSION} / {@code ACCEPTANCE} / {@code GUARD_CONFIRM} / {@code
 * QUESTION} / {@code APPROVAL}），落库统一规范化为本枚举名称。
 */
public enum HumanTodoType {

  /** 工具权限审批（对应 API 别名 {@code TOOL_PERMISSION}）。 */
  PERMISSION_APPROVAL,

  /** 任务成果人工验收（对应 API 别名 {@code ACCEPTANCE}）。 */
  TASK_ACCEPTANCE,

  /** Guard 拦截后确认是否继续（对应 API 别名 {@code GUARD_CONFIRM}）。 */
  GUARD_CONTINUE,

  /** Agent 提问澄清（对应 API 别名 {@code QUESTION}）。 */
  CLARIFICATION,

  /** 通用审批（对应 API 别名 {@code APPROVAL}）。 */
  GENERAL_APPROVAL;

  /**
   * 解析待办类型字符串（大小写不敏感，兼容 API 文档别名）。
   *
   * @param raw 原始类型字符串
   * @return 解析后的待办类型枚举
   * @throws BizException 类型为空或不合法时抛出 {@code COMMON_4000}
   */
  public static HumanTodoType parse(String raw) {
    if (raw == null || raw.isBlank()) {
      throw new BizException(CommonErrorCode.COMMON_4000, "待办类型不能为空");
    }
    String normalized = raw.trim().toUpperCase(Locale.ROOT);
    return switch (normalized) {
      case "PERMISSION_APPROVAL", "TOOL_PERMISSION" -> PERMISSION_APPROVAL;
      case "TASK_ACCEPTANCE", "ACCEPTANCE" -> TASK_ACCEPTANCE;
      case "GUARD_CONTINUE", "GUARD_CONFIRM" -> GUARD_CONTINUE;
      case "CLARIFICATION", "QUESTION" -> CLARIFICATION;
      case "GENERAL_APPROVAL", "APPROVAL" -> GENERAL_APPROVAL;
      default -> throw new BizException(CommonErrorCode.COMMON_4000, "不支持的待办类型: " + raw);
    };
  }
}
