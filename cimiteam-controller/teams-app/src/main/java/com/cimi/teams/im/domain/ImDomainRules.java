package com.cimi.teams.im.domain;

import com.cimi.teams.platform.core.error.BizException;
import com.cimi.teams.platform.core.error.CommonErrorCode;
import com.cimi.teams.platform.core.error.TeamsErrorCode;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.Objects;

/**
 * IM 领域业务规则与常量定义（纯 Java，无外部框架依赖）。
 *
 * <p>集中定义消息长度限制、撤回时间窗口、分页上限、WebSocket {@code SYNC} 截断阈值等核心不变量。
 */
public final class ImDomainRules {

  /** 消息纯文本最大长度（字符数，IM-020）。 */
  public static final int MAX_CONTENT_TEXT_LENGTH = 20_000;

  /** 会话列表摘要最大长度（对应 {@code im_conversation.last_message_preview}）。 */
  public static final int MAX_PREVIEW_LENGTH = 256;

  /** 普通成员消息撤回时间窗口（秒，IM-030）。 */
  public static final long RECALL_WINDOW_SECONDS = 120L;

  /** 消息分页默认条数（{@code phase1-api.md §7}）。 */
  public static final int DEFAULT_PAGE_LIMIT = 50;

  /** 消息分页最大条数（{@code phase1-api.md §7}）。 */
  public static final int MAX_PAGE_LIMIT = 200;

  /** WebSocket {@code SYNC} 触发截断（{@code truncated=true}）的序号差距阈值（R13）。 */
  public static final long WS_SYNC_TRUNCATE_GAP = 500L;

  /** WebSocket {@code SYNC} 单次普通补齐最大消息条数（R13）。 */
  public static final int WS_SYNC_BATCH_LIMIT = 100;

  /** 撤回后的会话列表摘要固定文案（{@code phase1-db-schema.md §8.1}）。 */
  public static final String RECALLED_PREVIEW_TEXT = "消息已撤回";

  /** 撤回墓碑消息事件名（R4）。 */
  public static final String TOMBSTONE_EVENT_MESSAGE_RECALLED = "MESSAGE_RECALLED";

  private ImDomainRules() {}

  /**
   * 校验文本/Markdown 消息正文非空且未超长。
   *
   * @param text 纯文本内容
   * @throws BizException 为空或超长时抛出 {@link TeamsErrorCode#IM_4222}
   */
  public static void validateTextContent(String text) {
    if (text == null || text.isBlank() || text.length() > MAX_CONTENT_TEXT_LENGTH) {
      throw new BizException(TeamsErrorCode.IM_4222);
    }
  }

  /**
   * 校验撤回操作是否在允许的时间窗口内（团队管理员不受时间窗口限制）。
   *
   * @param messageCreatedAt 原消息发送时间
   * @param now 当前时间
   * @param adminBypass 是否为团队管理员绕过时间窗口
   * @throws BizException 超时抛出 {@link TeamsErrorCode#IM_4221}
   */
  public static void assertWithinRecallWindow(
      LocalDateTime messageCreatedAt, LocalDateTime now, boolean adminBypass) {
    if (adminBypass) {
      return;
    }
    Objects.requireNonNull(messageCreatedAt, "messageCreatedAt must not be null");
    Objects.requireNonNull(now, "now must not be null");
    long elapsedSeconds = Duration.between(messageCreatedAt, now).getSeconds();
    if (elapsedSeconds > RECALL_WINDOW_SECONDS) {
      throw new BizException(TeamsErrorCode.IM_4221);
    }
  }

  /**
   * 校验并解析会话中的交互意图：{@code ASIDE} 仅允许在团队群组（{@code TEAM_CHANNEL}）使用。
   *
   * @param conversationType 会话类型
   * @param requested 请求的交互意图（可为 {@code null}，默认 {@link InteractionMode#NORMAL}）
   * @return 校验后的交互意图
   */
  public static InteractionMode resolveInteractionMode(
      ConversationType conversationType, InteractionMode requested) {
    InteractionMode mode = requested == null ? InteractionMode.NORMAL : requested;
    if (mode == InteractionMode.ASIDE && conversationType == ConversationType.TASK_THREAD) {
      throw new BizException(CommonErrorCode.COMMON_4000, "ASIDE 交互意图仅支持在团队群组中使用");
    }
    return mode;
  }

  /**
   * 归一化消息分页大小（默认 50，最大 200）。
   *
   * @param requestedLimit 请求的条数
   * @return 合法条数
   */
  public static int normalizePageLimit(Integer requestedLimit) {
    if (requestedLimit == null || requestedLimit <= 0) {
      return DEFAULT_PAGE_LIMIT;
    }
    return Math.min(requestedLimit, MAX_PAGE_LIMIT);
  }

  /**
   * 判断 WebSocket {@code SUB} 的断线补齐是否超过 500 差距而需要截断（R13）。
   *
   * @param clientLastSeq 客户端持有的最后序号
   * @param serverLastSeq 服务端会话最新序号
   * @return 差距严格大于 500 时返回 {@code true}
   */
  public static boolean shouldTruncateSync(long clientLastSeq, long serverLastSeq) {
    return (serverLastSeq - clientLastSeq) > WS_SYNC_TRUNCATE_GAP;
  }

  /**
   * 生成会话列表摘要文本（最长 256 字符）。
   *
   * @param text 原始纯文本
   * @return 截断后的摘要
   */
  public static String buildPreview(String text) {
    if (text == null || text.isBlank()) {
      return "";
    }
    String normalized = text.trim().replaceAll("\\s+", " ");
    if (normalized.length() <= MAX_PREVIEW_LENGTH) {
      return normalized;
    }
    return normalized.substring(0, MAX_PREVIEW_LENGTH);
  }
}
