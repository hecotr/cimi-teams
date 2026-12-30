package com.cimi.teams.approval.domain;

import com.cimi.teams.platform.core.error.BizException;
import com.cimi.teams.platform.core.error.CommonErrorCode;
import com.cimi.teams.platform.core.error.TeamsErrorCode;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDateTime;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collections;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 真人待办与人工验收纯领域规则（零框架依赖）。
 *
 * <p>集中封装待办状态流转校验（{@code VOIDED}/{@code EXPIRED} 抛 {@code TODO_4221}，已 {@code DECIDED} 抛 {@code
 * TODO_4091}）、决定取值与类型匹配校验（{@code TODO_4222}）、输入版本哈希计算（TD-034/035）及游标分页编解码。
 */
public final class TodoDomainRules {

  /** R21：Activation 进入终态时自动作废未决待办的标准原因。 */
  public static final String VOID_REASON_ACTIVATION_ENDED = "ACTIVATION_ENDED";

  /** 版本隔离（TD-034）：新产物版本提交导致旧轮次验收待办作废的原因。 */
  public static final String VOID_REASON_VERSION_SUPERSEDED = "VERSION_SUPERSEDED";

  /** 默认每页条数。 */
  public static final int DEFAULT_PAGE_LIMIT = 20;

  /** 最大每页条数。 */
  public static final int MAX_PAGE_LIMIT = 100;

  /** 标题最大长度。 */
  public static final int MAX_TITLE_LENGTH = 256;

  /** 作废原因最大长度。 */
  public static final int MAX_VOID_REASON_LENGTH = 256;

  /** 默认待办截止小时数（对应 {@code sys_config.todo.default_due_hours}）。 */
  public static final int DEFAULT_DUE_HOURS = 24;

  /** 游标内部时间与主键的分隔符。 */
  private static final String CURSOR_DELIMITER = "|";

  private TodoDomainRules() {}

  /**
   * 校验当前待办状态是否允许执行决定操作。
   *
   * <ul>
   *   <li>{@code VOIDED}：抛出 {@code TODO_4221}（R21，{@code details} 含 {@code voidReason}）
   *   <li>{@code EXPIRED}：抛出 {@code TODO_4221}（已过期）
   *   <li>{@code DECIDED}：抛出 {@code TODO_4091}（已被处理，{@code details} 含 {@code decision}）
   * </ul>
   *
   * @param status 当前待办状态
   * @param existingDecision 已有决定取值（{@code DECIDED} 时回传）
   * @param voidReason 作废原因（{@code VOIDED} 时回传）
   */
  public static void validateCanDecide(
      HumanTodoStatus status, String existingDecision, String voidReason) {
    if (status == null) {
      throw new BizException(CommonErrorCode.COMMON_4000, "待办状态不能为空");
    }
    if (status == HumanTodoStatus.VOIDED) {
      Map<String, Object> details = new LinkedHashMap<>();
      details.put("status", status.name());
      if (voidReason != null && !voidReason.isBlank()) {
        details.put("voidReason", voidReason);
      }
      throw new BizException(TeamsErrorCode.TODO_4221, "待办已作废，无法继续处理", details);
    }
    if (status == HumanTodoStatus.EXPIRED) {
      throw new BizException(
          TeamsErrorCode.TODO_4221, "待办已过期，无法继续处理", Map.of("status", status.name()));
    }
    if (status == HumanTodoStatus.DECIDED) {
      Map<String, Object> details = new LinkedHashMap<>();
      details.put("status", status.name());
      if (existingDecision != null && !existingDecision.isBlank()) {
        details.put("decision", existingDecision);
      }
      throw new BizException(TeamsErrorCode.TODO_4091, "待办已被处理，请刷新最新状态", details);
    }
  }

  /**
   * 校验决定取值是否与待办类型匹配，以及驳回/答复时是否填写了必填意见。
   *
   * @param type 待办类型
   * @param decision 决定取值
   * @param comment 意见或答复内容
   */
  public static void validateDecisionForType(
      HumanTodoType type, TodoDecisionValue decision, String comment) {
    if (type == null || decision == null) {
      throw new BizException(CommonErrorCode.COMMON_4000, "待办类型与决定取值不能为空");
    }
    if (!decision.isAllowedFor(type)) {
      throw new BizException(
          TeamsErrorCode.TODO_4222,
          "决定取值 " + decision.name() + " 不适用于待办类型 " + type.name(),
          Map.of("kind", type.name(), "decision", decision.name()));
    }
    if (decision.requiresComment() && (comment == null || comment.isBlank())) {
      String msg = decision == TodoDecisionValue.ANSWERED ? "回答 Agent 提问时答复内容不能为空" : "驳回或拒绝时必须填写原因";
      throw new BizException(CommonErrorCode.COMMON_4000, msg);
    }
  }

  /**
   * 校验非空标识字段。
   *
   * @param value 字段值
   * @param fieldLabel 字段中文说明
   * @return 去除首尾空白后的字段值
   */
  public static String validateRequiredId(String value, String fieldLabel) {
    if (value == null || value.isBlank()) {
      throw new BizException(CommonErrorCode.COMMON_4000, fieldLabel + "不能为空");
    }
    return value.trim();
  }

  /**
   * 校验待办标题非空且未超长。
   *
   * @param title 待办标题
   * @return 去除首尾空白后的标题
   */
  public static String validateTitle(String title) {
    if (title == null || title.isBlank()) {
      throw new BizException(CommonErrorCode.COMMON_4000, "待办标题不能为空");
    }
    String trimmed = title.trim();
    if (trimmed.length() > MAX_TITLE_LENGTH) {
      throw new BizException(CommonErrorCode.COMMON_4000, "待办标题长度不能超过 " + MAX_TITLE_LENGTH + " 字符");
    }
    return trimmed;
  }

  /**
   * 规范化作废原因，为空时回退至 {@link #VOID_REASON_ACTIVATION_ENDED}。
   *
   * @param reason 原始原因
   * @return 规范化后的作废原因
   */
  public static String normalizeVoidReason(String reason) {
    if (reason == null || reason.isBlank()) {
      return VOID_REASON_ACTIVATION_ENDED;
    }
    String trimmed = reason.trim();
    if (trimmed.length() > MAX_VOID_REASON_LENGTH) {
      return trimmed.substring(0, MAX_VOID_REASON_LENGTH);
    }
    return trimmed;
  }

  /**
   * 校验并规范化分页大小（默认 20，最大 100）。
   *
   * @param limit 请求传入的分页大小
   * @return 有效分页大小
   */
  public static int normalizeLimit(Integer limit) {
    if (limit == null) {
      return DEFAULT_PAGE_LIMIT;
    }
    if (limit <= 0 || limit > MAX_PAGE_LIMIT) {
      throw new BizException(
          CommonErrorCode.COMMON_4000, "分页大小 limit 必须在 1 到 " + MAX_PAGE_LIMIT + " 之间");
    }
    return limit;
  }

  /**
   * 判断待办是否已逾期（仅 {@code OPEN} 状态且 {@code dueAt} 早于当前时间视为逾期）。
   *
   * @param dueAt 截止时间
   * @param status 当前状态
   * @param now 当前时间
   * @return 已逾期返回 {@code true}
   */
  public static boolean isOverdue(LocalDateTime dueAt, HumanTodoStatus status, LocalDateTime now) {
    if (dueAt == null || status != HumanTodoStatus.OPEN || now == null) {
      return false;
    }
    return !dueAt.isAfter(now);
  }

  /**
   * 计算提交验收的产物版本列表 SHA-256 哈希（排序后拼接，用于 TD-034/TD-035 版本隔离与唯一约束）。
   *
   * @param artifactVersionIds 产物版本 ID 列表
   * @return 64 位小写十六进制 SHA-256 哈希
   */
  public static String computeInputHash(List<String> artifactVersionIds) {
    if (artifactVersionIds == null || artifactVersionIds.isEmpty()) {
      throw new BizException(TeamsErrorCode.TASK_4224, "提交人工验收必须绑定至少一个产物版本");
    }
    List<String> normalized = new ArrayList<>(artifactVersionIds.size());
    for (String id : artifactVersionIds) {
      if (id == null || id.isBlank()) {
        throw new BizException(CommonErrorCode.COMMON_4000, "产物版本 ID 不能为空");
      }
      normalized.add(id.trim());
    }
    Collections.sort(normalized);
    String joined = String.join(",", normalized);
    try {
      MessageDigest digest = MessageDigest.getInstance("SHA-256");
      byte[] hash = digest.digest(joined.getBytes(StandardCharsets.UTF_8));
      return HexFormat.of().formatHex(hash);
    } catch (NoSuchAlgorithmException ex) {
      throw new IllegalStateException("SHA-256 algorithm unavailable", ex);
    }
  }

  /**
   * 编码游标分页令牌。
   *
   * @param createTime 创建时间
   * @param id 主键 ID
   * @return Base64 URL 编码的游标字符串
   */
  public static String encodeCursor(LocalDateTime createTime, String id) {
    String raw = createTime.toString() + CURSOR_DELIMITER + id;
    return Base64.getUrlEncoder()
        .withoutPadding()
        .encodeToString(raw.getBytes(StandardCharsets.UTF_8));
  }

  /**
   * 解码游标分页令牌。
   *
   * @param cursor 游标字符串
   * @return 解码后的时间与主键二元组
   * @throws BizException 游标非法时抛出 {@code COMMON_4000}
   */
  public static CursorToken decodeCursor(String cursor) {
    try {
      String decoded =
          new String(Base64.getUrlDecoder().decode(cursor.trim()), StandardCharsets.UTF_8);
      int idx = decoded.indexOf(CURSOR_DELIMITER);
      if (idx <= 0 || idx >= decoded.length() - 1) {
        throw new BizException(CommonErrorCode.COMMON_4000, "无效的分页游标");
      }
      LocalDateTime createTime = LocalDateTime.parse(decoded.substring(0, idx));
      String id = decoded.substring(idx + 1);
      return new CursorToken(createTime, id);
    } catch (IllegalArgumentException | DateTimeParseException ex) {
      throw new BizException(CommonErrorCode.COMMON_4000, "无效的分页游标");
    }
  }

  /**
   * 游标解码结果。
   *
   * @param createTime 创建时间
   * @param id 主键 ID
   */
  public record CursorToken(LocalDateTime createTime, String id) {}
}
