package com.cimi.teams.notification.domain;

import com.cimi.teams.platform.core.error.BizException;
import com.cimi.teams.platform.core.error.CommonErrorCode;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.time.format.DateTimeParseException;
import java.util.Base64;
import java.util.Objects;

/**
 * 站内通知未读计数策略与字段校验工具类。
 *
 * <p>纯 Java 领域逻辑（零 Spring/MyBatis/Kafka 依赖），集中封装：
 *
 * <ul>
 *   <li>未读数 99 上限展示与溢出判断规则（对齐 {@code phase1-api.md §13}）
 *   <li>通知标题、正文、类型、跳转链接的非空与长度约束
 *   <li>游标分页条数标准化与游标编解码规则
 * </ul>
 */
public final class NotificationUnreadPolicy {

  /** 未读角标展示上限（超过该值截断为 99 并置溢出标志）。 */
  public static final int MAX_DISPLAY_UNREAD_COUNT = 99;

  /** 未读溢出角标展示文案。 */
  public static final String OVERFLOW_BADGE_TEXT = "99+";

  /** 通知标题最大长度（对齐 {@code nt_notification.title varchar(256)}）。 */
  public static final int MAX_TITLE_LENGTH = 256;

  /** 通知正文最大长度（对齐 {@code nt_notification.body varchar(1024)}）。 */
  public static final int MAX_BODY_LENGTH = 1024;

  /** 通知细分类型最大长度（对齐 {@code nt_notification.type varchar(32)}）。 */
  public static final int MAX_TYPE_LENGTH = 32;

  /** 关联对象类型最大长度（对齐 {@code nt_notification.ref_type varchar(32)}）。 */
  public static final int MAX_REF_TYPE_LENGTH = 32;

  /** 关联对象 ID 最大长度（对齐 {@code nt_notification.ref_id varchar(64)}）。 */
  public static final int MAX_REF_ID_LENGTH = 64;

  /** 前端跳转链接最大长度（对齐 {@code nt_notification.link varchar(512)}）。 */
  public static final int MAX_LINK_LENGTH = 512;

  /** 列表查询默认分页大小。 */
  public static final int DEFAULT_PAGE_LIMIT = 20;

  /** 列表查询最大分页大小（对齐 {@code phase1-api.md §0.3}）。 */
  public static final int MAX_PAGE_LIMIT = 100;

  private static final String CURSOR_DELIMITER = "|";
  private static final int CURSOR_PARTS = 2;

  private NotificationUnreadPolicy() {
    throw new UnsupportedOperationException("Utility class cannot be instantiated");
  }

  /**
   * 按 99 上限规则截断未读计数（负数视为 0）。
   *
   * @param rawCount 原始未读条数
   * @return 截断后的展示未读数（范围 {@code [0, 99]}）
   */
  public static int capDisplayCount(long rawCount) {
    if (rawCount <= 0L) {
      return 0;
    }
    return (int) Math.min(rawCount, MAX_DISPLAY_UNREAD_COUNT);
  }

  /**
   * 判断未读数是否超出 99 上限。
   *
   * @param rawCount 原始未读条数
   * @return 若大于 99 返回 {@code true}，否则返回 {@code false}
   */
  public static boolean isOverflow(long rawCount) {
    return rawCount > MAX_DISPLAY_UNREAD_COUNT;
  }

  /**
   * 格式化未读角标文案（超过 99 返回 {@code "99+"}，否则返回非负整数字符串）。
   *
   * @param rawCount 原始未读条数
   * @return 角标展示文案
   */
  public static String formatBadgeText(long rawCount) {
    if (isOverflow(rawCount)) {
      return OVERFLOW_BADGE_TEXT;
    }
    return String.valueOf(Math.max(0L, rawCount));
  }

  /**
   * 校验并规范化通知接收人用户 ID。
   *
   * @param userId 用户 ID
   * @return 去除首尾空白后的用户 ID
   * @throws BizException 当用户 ID 为空时抛出 {@link CommonErrorCode#COMMON_4000}
   */
  public static String validateUserId(String userId) {
    if (userId == null || userId.isBlank()) {
      throw new BizException(CommonErrorCode.COMMON_4000, "通知接收人 userId 不能为空");
    }
    return userId.trim();
  }

  /**
   * 校验并规范化通知 ID。
   *
   * @param notificationId 通知 ID
   * @return 去除首尾空白后的通知 ID
   * @throws BizException 当通知 ID 为空时抛出 {@link CommonErrorCode#COMMON_4000}
   */
  public static String validateNotificationId(String notificationId) {
    if (notificationId == null || notificationId.isBlank()) {
      throw new BizException(CommonErrorCode.COMMON_4000, "通知 ID 不能为空");
    }
    return notificationId.trim();
  }

  /**
   * 校验并规范化通知标题（非空且不超过 256 字符）。
   *
   * @param rawTitle 原始标题
   * @return 去除首尾空白后的标题
   * @throws BizException 当标题为空或超长时抛出 {@link CommonErrorCode#COMMON_4000}
   */
  public static String validateTitle(String rawTitle) {
    if (rawTitle == null || rawTitle.isBlank()) {
      throw new BizException(CommonErrorCode.COMMON_4000, "通知标题不能为空");
    }
    String normalized = rawTitle.trim();
    if (normalized.length() > MAX_TITLE_LENGTH) {
      throw new BizException(
          CommonErrorCode.COMMON_4000, "通知标题长度不能超过 " + MAX_TITLE_LENGTH + " 个字符");
    }
    return normalized;
  }

  /**
   * 校验并规范化通知正文（非空且不超过 1024 字符）。
   *
   * @param rawBody 原始正文
   * @return 去除首尾空白后的正文
   * @throws BizException 当正文为空或超长时抛出 {@link CommonErrorCode#COMMON_4000}
   */
  public static String validateBody(String rawBody) {
    if (rawBody == null || rawBody.isBlank()) {
      throw new BizException(CommonErrorCode.COMMON_4000, "通知正文不能为空");
    }
    String normalized = rawBody.trim();
    if (normalized.length() > MAX_BODY_LENGTH) {
      throw new BizException(CommonErrorCode.COMMON_4000, "通知正文长度不能超过 " + MAX_BODY_LENGTH + " 个字符");
    }
    return normalized;
  }

  /**
   * 校验并规范化通知细分类型（非空且不超过 32 字符）。
   *
   * @param rawType 原始细分类型
   * @return 去除首尾空白后的细分类型
   * @throws BizException 当细分类型为空或超长时抛出 {@link CommonErrorCode#COMMON_4000}
   */
  public static String validateType(String rawType) {
    if (rawType == null || rawType.isBlank()) {
      throw new BizException(CommonErrorCode.COMMON_4000, "通知类型不能为空");
    }
    String normalized = rawType.trim();
    if (normalized.length() > MAX_TYPE_LENGTH) {
      throw new BizException(CommonErrorCode.COMMON_4000, "通知类型长度不能超过 " + MAX_TYPE_LENGTH + " 个字符");
    }
    return normalized;
  }

  /**
   * 校验并规范化可选字符串字段。
   *
   * @param raw 原始值
   * @param fieldName 字段中文名
   * @param maxLength 最大允许长度
   * @return 规范化后的值，空白时返回 {@code null}
   * @throws BizException 当长度越界时抛出 {@link CommonErrorCode#COMMON_4000}
   */
  public static String validateOptionalText(String raw, String fieldName, int maxLength) {
    if (raw == null || raw.isBlank()) {
      return null;
    }
    String normalized = raw.trim();
    if (normalized.length() > maxLength) {
      throw new BizException(
          CommonErrorCode.COMMON_4000, fieldName + "长度不能超过 " + maxLength + " 个字符");
    }
    return normalized;
  }

  /**
   * 标准化分页大小：空值回落默认 20，超过 100 钳制为 100，小于 1 抛出参数异常。
   *
   * @param rawLimit 请求传入的分页大小
   * @return 合法分页大小（{@code [1, 100]}）
   * @throws BizException 当 {@code rawLimit < 1} 时抛出 {@link CommonErrorCode#COMMON_4000}
   */
  public static int normalizeLimit(Integer rawLimit) {
    if (rawLimit == null) {
      return DEFAULT_PAGE_LIMIT;
    }
    if (rawLimit < 1) {
      throw new BizException(CommonErrorCode.COMMON_4000, "分页大小 limit 必须大于 0");
    }
    return Math.min(rawLimit, MAX_PAGE_LIMIT);
  }

  /**
   * 将 {@code (createTime, id)} 编码为 URL 安全的 Base64 游标字符串。
   *
   * @param createTime 记录创建时间
   * @param id 记录主键 ID
   * @return 编码后的游标字符串
   */
  public static String encodeCursor(LocalDateTime createTime, String id) {
    Objects.requireNonNull(createTime, "createTime must not be null");
    Objects.requireNonNull(id, "id must not be null");
    String raw = createTime + CURSOR_DELIMITER + id;
    return Base64.getUrlEncoder()
        .withoutPadding()
        .encodeToString(raw.getBytes(StandardCharsets.UTF_8));
  }

  /**
   * 解码游标字符串为 {@link CursorToken}。
   *
   * @param cursor 游标字符串
   * @return 解码后的游标令牌
   * @throws BizException 当游标格式非法时抛出 {@link CommonErrorCode#COMMON_4000}
   */
  public static CursorToken decodeCursor(String cursor) {
    if (cursor == null || cursor.isBlank()) {
      throw new BizException(CommonErrorCode.COMMON_4000, "分页游标不能为空");
    }
    try {
      byte[] decoded = Base64.getUrlDecoder().decode(cursor.trim());
      String raw = new String(decoded, StandardCharsets.UTF_8);
      String[] parts = raw.split("\\|", -1);
      if (parts.length != CURSOR_PARTS || parts[0].isBlank() || parts[1].isBlank()) {
        throw new BizException(CommonErrorCode.COMMON_4000, "分页游标格式非法");
      }
      LocalDateTime createTime = LocalDateTime.parse(parts[0]);
      return new CursorToken(createTime, parts[1]);
    } catch (IllegalArgumentException | DateTimeParseException ex) {
      throw new BizException(CommonErrorCode.COMMON_4000, "分页游标格式非法");
    }
  }

  /**
   * 解码后的游标值对象。
   *
   * @param createTime 游标锚点创建时间
   * @param id 游标锚点通知 ID
   */
  public record CursorToken(LocalDateTime createTime, String id) {}
}
