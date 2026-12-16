package com.cimi.teams.search.domain;

import com.cimi.teams.platform.core.error.BizException;
import com.cimi.teams.platform.core.error.CommonErrorCode;
import java.time.LocalDateTime;
import java.util.Locale;

/**
 * 搜索过滤与摘要生成领域规则（纯 Java 领域类，禁止引入任何框架依赖）。
 *
 * <p>提供分页上限裁剪、关键词规范化、消息与任务匹配判定以及命中上下文摘要截取。
 */
public final class SearchFilterPolicy {

  /** 默认单次返回条数上限。 */
  public static final int DEFAULT_LIMIT = 20;

  /** 允许的最大单次返回条数。 */
  public static final int MAX_LIMIT = 100;

  /** 单次向 IM 分页拉取的批次大小。 */
  public static final int MESSAGE_SCAN_BATCH_SIZE = 200;

  /** 单次会话消息搜索最大扫描页数（避免无界全表扫描）。 */
  public static final int MAX_SCAN_PAGES = 20;

  /** 已撤回消息状态常量。 */
  public static final String STATUS_RECALLED = "RECALLED";

  private static final int SNIPPET_CONTEXT_RADIUS = 40;
  private static final int MAX_SNIPPET_LENGTH = 120;

  private SearchFilterPolicy() {}

  /**
   * 校验必填业务标识（如会话 ID 或团队 ID）。
   *
   * @param value 原始标识
   * @param fieldName 字段中文名
   * @return 去除首尾空白后的合法标识
   */
  public static String requireId(String value, String fieldName) {
    if (value == null || value.isBlank()) {
      throw new BizException(CommonErrorCode.COMMON_4000, fieldName + "不能为空");
    }
    return value.trim();
  }

  /**
   * 规范化可选关键词。
   *
   * @param rawKeyword 原始关键词
   * @return 去除首尾空白后的关键词，为空白时返回 {@code null}
   */
  public static String normalizeKeyword(String rawKeyword) {
    if (rawKeyword == null || rawKeyword.isBlank()) {
      return null;
    }
    return rawKeyword.trim();
  }

  /**
   * 规范化搜索结果数量上限。
   *
   * @param requestedLimit 请求上限（可为空）
   * @return 裁剪到 {@code [1, 100]} 区间的有效上限
   */
  public static int normalizeLimit(Integer requestedLimit) {
    if (requestedLimit == null || requestedLimit <= 0) {
      return DEFAULT_LIMIT;
    }
    return Math.min(requestedLimit, MAX_LIMIT);
  }

  /**
   * 校验时间范围合法性（当起止时间均提供时，起始时间不得晚于结束时间）。
   *
   * @param fromTime 起始时间
   * @param toTime 结束时间
   */
  public static void validateTimeRange(LocalDateTime fromTime, LocalDateTime toTime) {
    if (fromTime != null && toTime != null && fromTime.isAfter(toTime)) {
      throw new BizException(CommonErrorCode.COMMON_4000, "起始时间不能晚于结束时间");
    }
  }

  /**
   * 判断消息是否满足会话内搜索条件（SR-002）。
   *
   * @param status 消息状态
   * @param contentText 纯文本内容
   * @param senderMemberId 消息发送者成员 ID
   * @param createTime 消息创建时间
   * @param keyword 规范化后的关键词（可空）
   * @param filterSenderId 筛选发送者成员 ID（可空）
   * @param fromTime 起始时间（可空）
   * @param toTime 结束时间（可空）
   * @return 命中返回 {@code true}
   */
  public static boolean matchesMessage(
      String status,
      String contentText,
      String senderMemberId,
      LocalDateTime createTime,
      String keyword,
      String filterSenderId,
      LocalDateTime fromTime,
      LocalDateTime toTime) {
    if (STATUS_RECALLED.equalsIgnoreCase(status)) {
      return false;
    }
    if (filterSenderId != null
        && !filterSenderId.isBlank()
        && !filterSenderId.trim().equals(senderMemberId)) {
      return false;
    }
    if (fromTime != null && (createTime == null || createTime.isBefore(fromTime))) {
      return false;
    }
    if (toTime != null && (createTime == null || createTime.isAfter(toTime))) {
      return false;
    }
    if (keyword != null) {
      return containsIgnoreCase(contentText, keyword);
    }
    return true;
  }

  /**
   * 判断任务是否满足团队任务搜索条件（SR-003）。
   *
   * @param title 任务标题
   * @param description 任务描述
   * @param status 任务状态
   * @param priority 任务优先级
   * @param assigneeMemberId 执行者成员 ID
   * @param keyword 规范化后的关键词（可空）
   * @param filterStatus 状态筛选（可空）
   * @param filterPriority 优先级筛选（可空）
   * @param filterAssigneeId 执行者筛选（可空）
   * @return 命中返回 {@code true}
   */
  public static boolean matchesTask(
      String title,
      String description,
      String status,
      String priority,
      String assigneeMemberId,
      String keyword,
      String filterStatus,
      String filterPriority,
      String filterAssigneeId) {
    if (filterStatus != null
        && !filterStatus.isBlank()
        && !filterStatus.trim().equalsIgnoreCase(status)) {
      return false;
    }
    if (filterPriority != null
        && !filterPriority.isBlank()
        && !filterPriority.trim().equalsIgnoreCase(priority)) {
      return false;
    }
    if (filterAssigneeId != null
        && !filterAssigneeId.isBlank()
        && !filterAssigneeId.trim().equals(assigneeMemberId)) {
      return false;
    }
    if (keyword != null) {
      return containsIgnoreCase(title, keyword) || containsIgnoreCase(description, keyword);
    }
    return true;
  }

  /**
   * 为命中的文本生成截断后的上下文摘要。
   *
   * @param contentText 原始纯文本
   * @param keyword 关键词（可空）
   * @return 上下文摘要字符串
   */
  public static String buildSnippet(String contentText, String keyword) {
    if (contentText == null || contentText.isEmpty()) {
      return "";
    }
    if (keyword == null || keyword.isEmpty()) {
      return contentText.length() <= MAX_SNIPPET_LENGTH
          ? contentText
          : contentText.substring(0, MAX_SNIPPET_LENGTH) + "...";
    }
    String lowerText = contentText.toLowerCase(Locale.ROOT);
    String lowerKeyword = keyword.toLowerCase(Locale.ROOT);
    int idx = lowerText.indexOf(lowerKeyword);
    if (idx < 0) {
      return contentText.length() <= MAX_SNIPPET_LENGTH
          ? contentText
          : contentText.substring(0, MAX_SNIPPET_LENGTH) + "...";
    }
    int start = Math.max(0, idx - SNIPPET_CONTEXT_RADIUS);
    int end = Math.min(contentText.length(), idx + keyword.length() + SNIPPET_CONTEXT_RADIUS);
    String prefix = start > 0 ? "..." : "";
    String suffix = end < contentText.length() ? "..." : "";
    return prefix + contentText.substring(start, end) + suffix;
  }

  private static boolean containsIgnoreCase(String text, String keyword) {
    if (text == null || text.isEmpty()) {
      return false;
    }
    return text.toLowerCase(Locale.ROOT).contains(keyword.toLowerCase(Locale.ROOT));
  }
}
