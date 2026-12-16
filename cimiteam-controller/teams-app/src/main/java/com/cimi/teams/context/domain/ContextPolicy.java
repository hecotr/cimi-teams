package com.cimi.teams.context.domain;

import com.cimi.teams.platform.core.error.BizException;
import com.cimi.teams.platform.core.error.CommonErrorCode;

/**
 * 共享上下文与会话摘要纯领域规则校验器（零框架依赖）。
 *
 * <p>集中校验会话 ID、分段摘要序号区间、摘要正文、作用域 ID、条目标题、条目正文及可选字段长度约束，并定义摘要替代判定规则。
 */
public final class ContextPolicy {

  /** 最小合法消息序号（会话消息 seq 从 1 开始）。 */
  public static final long MIN_SEQ = 1L;

  /** 初始上下文条目版本号。 */
  public static final int INITIAL_ITEM_VERSION = 1;

  /** 主键/关联 ID 最大长度。 */
  public static final int MAX_ID_LENGTH = 64;

  /** 模型标识最大长度。 */
  public static final int MAX_MODEL_LENGTH = 128;

  /** 条目标题最大长度。 */
  public static final int MAX_TITLE_LENGTH = 256;

  /** 关联对象类型最大长度。 */
  public static final int MAX_REF_TYPE_LENGTH = 32;

  private ContextPolicy() {}

  /**
   * 校验会话 ID 非空且不超过最大长度。
   *
   * @param conversationId 会话 ID
   * @return 去除首尾空白后的会话 ID
   */
  public static String validateConversationId(String conversationId) {
    return validateRequiredText(conversationId, "会话 ID", MAX_ID_LENGTH);
  }

  /**
   * 校验作用域 ID 非空且不超过最大长度。
   *
   * @param scopeId 作用域 ID
   * @return 去除首尾空白后的作用域 ID
   */
  public static String validateScopeId(String scopeId) {
    return validateRequiredText(scopeId, "作用域 ID", MAX_ID_LENGTH);
  }

  /**
   * 校验分段摘要覆盖的消息序号范围：要求 {@code fromSeq >= 1} 且 {@code toSeq >= fromSeq}。
   *
   * @param fromSeq 起始消息序号
   * @param toSeq 结束消息序号
   */
  public static void validateSeqRange(long fromSeq, long toSeq) {
    if (fromSeq < MIN_SEQ) {
      throw new BizException(CommonErrorCode.COMMON_4000, "摘要起始序号 fromSeq 必须大于等于 1");
    }
    if (toSeq < fromSeq) {
      throw new BizException(CommonErrorCode.COMMON_4000, "摘要结束序号 toSeq 不能小于起始序号 fromSeq");
    }
  }

  /**
   * 判断新摘要是否应当替代历史有效摘要（当新摘要覆盖的结束序号大于等于历史摘要结束序号时替代）。
   *
   * @param existingToSeq 历史有效摘要结束序号
   * @param newToSeq 新摘要结束序号
   * @return {@code true} 表示历史摘要应被标记为已替代
   */
  public static boolean shouldSupersede(long existingToSeq, long newToSeq) {
    return newToSeq >= existingToSeq;
  }

  /**
   * 校验摘要正文非空。
   *
   * @param summary 摘要正文
   * @return 去除首尾空白后的摘要正文
   */
  public static String validateSummary(String summary) {
    if (summary == null || summary.isBlank()) {
      throw new BizException(CommonErrorCode.COMMON_4000, "会话摘要正文不能为空");
    }
    return summary.trim();
  }

  /**
   * 校验上下文条目标题非空且长度不超限。
   *
   * @param title 条目标题
   * @return 去除首尾空白后的条目标题
   */
  public static String validateTitle(String title) {
    return validateRequiredText(title, "上下文条目标题", MAX_TITLE_LENGTH);
  }

  /**
   * 校验上下文条目正文非空。
   *
   * @param content 条目正文
   * @return 去除首尾空白后的条目正文
   */
  public static String validateContent(String content) {
    if (content == null || content.isBlank()) {
      throw new BizException(CommonErrorCode.COMMON_4000, "上下文条目正文不能为空");
    }
    return content.trim();
  }

  /**
   * 校验可选文本字段：空白返回 {@code null}，否则校验最大长度。
   *
   * @param raw 原始文本
   * @param fieldLabel 字段中文名
   * @param maxLength 允许的最大长度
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
