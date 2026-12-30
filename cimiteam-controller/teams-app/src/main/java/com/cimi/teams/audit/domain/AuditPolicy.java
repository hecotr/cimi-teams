package com.cimi.teams.audit.domain;

import com.cimi.teams.platform.core.error.BizException;
import com.cimi.teams.platform.core.error.CommonErrorCode;
import java.time.LocalDateTime;

/**
 * 审计日志纯领域校验规则（零框架依赖，覆盖 AD-009）。
 *
 * <p>集中定义审计字段长度上限、时间区间合法性校验与查询条数规范化规则。
 */
public final class AuditPolicy {

  /** 默认查询审计日志条数上限。 */
  public static final int DEFAULT_LIMIT = 50;

  /** 单次查询审计日志最大条数上限。 */
  public static final int MAX_LIMIT = 200;

  /** 通用 ID、动作、展示名、IP 与 Trace ID 最大长度。 */
  public static final int MAX_ID_LENGTH = 64;

  /** 资源类型最大长度。 */
  public static final int MAX_RESOURCE_TYPE_LENGTH = 32;

  /** 变更摘要最大长度。 */
  public static final int MAX_SUMMARY_LENGTH = 1024;

  private AuditPolicy() {}

  /**
   * 校验审计动作编码非空且不超长。
   *
   * @param action 动作编码
   * @return 规范化后的动作编码
   */
  public static String validateAction(String action) {
    return validateRequiredText(action, "审计动作 action", MAX_ID_LENGTH);
  }

  /**
   * 校验审计资源类型非空且不超长。
   *
   * @param resourceType 资源类型
   * @return 规范化后的资源类型
   */
  public static String validateResourceType(String resourceType) {
    return validateRequiredText(resourceType, "审计资源类型 resourceType", MAX_RESOURCE_TYPE_LENGTH);
  }

  /**
   * 校验时间查询区间合法性：同时提供起止时间时要求 {@code !fromTime.isAfter(toTime)}。
   *
   * @param fromTime 起始时间（可空）
   * @param toTime 结束时间（可空）
   */
  public static void validateTimeRange(LocalDateTime fromTime, LocalDateTime toTime) {
    if (fromTime != null && toTime != null && fromTime.isAfter(toTime)) {
      throw new BizException(CommonErrorCode.COMMON_4000, "查询起始时间 fromTime 不能晚于结束时间 toTime");
    }
  }

  /**
   * 规范化查询条数上限：为空或非正数时取 {@link #DEFAULT_LIMIT}，超过 {@link #MAX_LIMIT} 时截断。
   *
   * @param limit 请求条数
   * @return 规范化后的查询条数
   */
  public static int normalizeLimit(Integer limit) {
    if (limit == null || limit <= 0) {
      return DEFAULT_LIMIT;
    }
    return Math.min(limit, MAX_LIMIT);
  }

  /**
   * 校验可选文本字段：空白返回 {@code null}，否则校验最大长度。
   *
   * @param raw 原始文本
   * @param fieldLabel 字段中文名
   * @param maxLength 最大允许长度
   * @return 规范化后的文本或 {@code null}
   */
  public static String validateOptionalText(String raw, String fieldLabel, int maxLength) {
    if (raw == null || raw.isBlank()) {
      return null;
    }
    String trimmed = raw.trim();
    if (trimmed.length() > maxLength) {
      throw new BizException(CommonErrorCode.COMMON_4000, fieldLabel + "长度不能超过 " + maxLength);
    }
    return trimmed;
  }

  private static String validateRequiredText(String raw, String fieldLabel, int maxLength) {
    if (raw == null || raw.isBlank()) {
      throw new BizException(CommonErrorCode.COMMON_4000, fieldLabel + "不能为空");
    }
    String trimmed = raw.trim();
    if (trimmed.length() > maxLength) {
      throw new BizException(CommonErrorCode.COMMON_4000, fieldLabel + "长度不能超过 " + maxLength);
    }
    return trimmed;
  }
}
