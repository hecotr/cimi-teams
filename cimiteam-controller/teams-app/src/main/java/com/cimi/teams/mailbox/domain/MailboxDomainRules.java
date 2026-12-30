package com.cimi.teams.mailbox.domain;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.Collection;

/**
 * Mailbox 与 Activation 核心领域规则（纯 Java，零框架依赖）。
 *
 * <p>集中封装统一 fencing 校验（R18）、指数退避重试计算、终态判定与乱序上报拦截（R7）、{@code consumed_seq} 游标推进判定（R19）、{@code
 * chain_depth} 聚合与传播（R25）、流式草稿终止帧映射（R6）以及 MCP {@code post_message} 自动去重键生成（R3）。
 */
public final class MailboxDomainRules {

  /** 指数退避基础延迟（5 秒）。 */
  public static final Duration BASE_RETRY_BACKOFF = Duration.ofSeconds(5);

  /** 指数退避最大延迟上限（5 分钟）。 */
  public static final Duration MAX_RETRY_BACKOFF = Duration.ofMinutes(5);

  /** 默认最大重试次数。 */
  public static final int DEFAULT_MAX_ATTEMPTS = 5;

  /** 指数退避位移上限，防止整数溢出。 */
  private static final int MAX_EXPONENT_SHIFT = 16;

  /** 自动去重哈希截取长度（16 位十六进制）。 */
  private static final int AUTO_DEDUP_HASH_HEX_LENGTH = 16;

  /** 默认单批最大领取条数。 */
  public static final int DEFAULT_CLAIM_MAX_ITEMS = 20;

  /** 单批最大领取条数上限。 */
  public static final int MAX_CLAIM_ITEMS = 100;

  /** 流式终止帧类型：正常结束。 */
  public static final String FRAME_STREAM_END = "STREAM_END";

  /** 流式终止帧类型：异常或无文本中止。 */
  public static final String FRAME_STREAM_ABORT = "STREAM_ABORT";

  private MailboxDomainRules() {}

  /**
   * 校验统一 fencing 条件（R18）。
   *
   * <p>要求租约当前存在有效持有者（{@code holderWorkerId} 非空）、绑定的 {@code activationId} 一致且 {@code fencingToken}
   * 精确匹配；当 {@code requireNotExpired=true}（如 {@code RenewLease}）时额外要求 {@code expiresAt >= now}。
   *
   * @param leaseActivationId 租约当前绑定的 Activation ID
   * @param leaseFencingToken 租约当前 fencing token
   * @param holderWorkerId 租约当前持有者 Worker ID
   * @param expiresAt 租约过期时间
   * @param requestActivationId 请求携带的 Activation ID
   * @param requestFencingToken 请求携带的 fencing token
   * @param now 当前时间
   * @param requireNotExpired 是否额外要求租约未过期（{@code RenewLease} 传 {@code true}）
   * @return 满足条件返回 {@code true}，否则返回 {@code false}
   */
  public static boolean isFencingValid(
      String leaseActivationId,
      long leaseFencingToken,
      String holderWorkerId,
      LocalDateTime expiresAt,
      String requestActivationId,
      long requestFencingToken,
      LocalDateTime now,
      boolean requireNotExpired) {
    if (holderWorkerId == null || holderWorkerId.isBlank()) {
      return false;
    }
    if (leaseActivationId == null || requestActivationId == null) {
      return false;
    }
    if (!leaseActivationId.equals(requestActivationId)) {
      return false;
    }
    if (leaseFencingToken != requestFencingToken) {
      return false;
    }
    if (requireNotExpired) {
      return expiresAt != null && now != null && !expiresAt.isBefore(now);
    }
    return true;
  }

  /**
   * 计算第 {@code attempt} 次失败后的指数退避重试延迟（上限 5 分钟）。
   *
   * @param attempt 失败后的尝试次数（从 1 开始）
   * @return 退避延迟时长
   */
  public static Duration calculateRetryBackoff(int attempt) {
    int effectiveAttempt = Math.max(attempt, 1);
    int shift = Math.min(effectiveAttempt - 1, MAX_EXPONENT_SHIFT);
    long multiplier = 1L << shift;
    long delaySeconds = BASE_RETRY_BACKOFF.toSeconds() * multiplier;
    long cappedSeconds = Math.min(delaySeconds, MAX_RETRY_BACKOFF.toSeconds());
    return Duration.ofSeconds(cappedSeconds);
  }

  /**
   * 判断给定尝试次数是否仍允许重试。
   *
   * @param nextAttempt 递增后的尝试次数
   * @param maxAttempts 最大允许尝试次数
   * @return 小于最大尝试次数返回 {@code true}
   */
  public static boolean canRetry(int nextAttempt, int maxAttempts) {
    int effectiveMax = maxAttempts > 0 ? maxAttempts : DEFAULT_MAX_ATTEMPTS;
    return nextAttempt < effectiveMax;
  }

  /**
   * 判断 Activation 状态是否为终态（R7）。
   *
   * @param status 状态字符串
   * @return 终态返回 {@code true}
   */
  public static boolean isTerminalActivation(String status) {
    return ActivationStatus.parse(status).map(ActivationStatus::isTerminal).orElse(false);
  }

  /**
   * 判断 Worker 上报的状态序号是否应当被接受（单调递增且当前 Activation 未进入终态）。
   *
   * @param currentStatus 当前 Activation 状态
   * @param currentStatusSeq 当前已记录的最大 {@code status_seq}
   * @param incomingStatusSeq 本次上报的 {@code status_seq}
   * @return 应当接受返回 {@code true}，乱序或已终态返回 {@code false}
   */
  public static boolean shouldAcceptStatusReport(
      String currentStatus, int currentStatusSeq, int incomingStatusSeq) {
    if (isTerminalActivation(currentStatus)) {
      return false;
    }
    return incomingStatusSeq > currentStatusSeq;
  }

  /**
   * 判断本次 Turn 结束是否应当推进 {@code sess_member_session.consumed_seq}（R19）。
   *
   * <p>仅当终态为 {@link ActivationStatus#SUCCEEDED} 或 {@link ActivationStatus#YIELDED}，且 {@code
   * reportedConsumedSeq > currentConsumedSeq} 时推进。
   *
   * @param outcome 本次 Turn 终态
   * @param currentConsumedSeq 当前会话已消费游标
   * @param reportedConsumedSeq Worker 回传的消费游标
   * @return 应当推进返回 {@code true}
   */
  public static boolean shouldAdvanceConsumedSeq(
      ActivationStatus outcome, long currentConsumedSeq, long reportedConsumedSeq) {
    if (outcome == null) {
      return false;
    }
    boolean outcomeAllowed =
        outcome == ActivationStatus.SUCCEEDED || outcome == ActivationStatus.YIELDED;
    return outcomeAllowed && reportedConsumedSeq > currentConsumedSeq;
  }

  /**
   * 按 R25 聚合规则计算批次 Activation 的 {@code chain_depth}（取本批所有待办 {@code chain_depth} 的最大值）。
   *
   * @param itemChainDepths 本批待办的 {@code chain_depth} 集合
   * @return 聚合后的非负深度值（空集合返回 0）
   */
  public static int aggregateChainDepth(Collection<Integer> itemChainDepths) {
    if (itemChainDepths == null || itemChainDepths.isEmpty()) {
      return 0;
    }
    int max = 0;
    for (Integer depth : itemChainDepths) {
      if (depth != null && depth > max) {
        max = depth;
      }
    }
    return max;
  }

  /**
   * 计算 Agent 经 MCP 发起后续动作时的下一跳 {@code chain_depth}（R25：{@code activation.chain_depth + 1}）。
   *
   * @param activationChainDepth 当前 Activation 的链路深度
   * @return 下一跳链路深度
   */
  public static int nextChainDepth(int activationChainDepth) {
    return Math.max(activationChainDepth, 0) + 1;
  }

  /**
   * 根据 Turn 终态与是否有最终输出文本，判定应当向 IM 流式通道发送的终止帧类型（R6）。
   *
   * <ul>
   *   <li>{@link ActivationStatus#SUCCEEDED} → {@code STREAM_END}
   *   <li>{@link ActivationStatus#YIELDED} 且有非空文本 → {@code STREAM_END}
   *   <li>{@link ActivationStatus#YIELDED} 且无文本 → {@code STREAM_ABORT}
   *   <li>{@link ActivationStatus#FAILED} / {@link ActivationStatus#CANCELLED} → {@code
   *       STREAM_ABORT}
   * </ul>
   *
   * @param outcome Turn 终态
   * @param hasFinalText 是否存在非空最终文本
   * @return {@value #FRAME_STREAM_END} 或 {@value #FRAME_STREAM_ABORT}
   */
  public static String resolveTerminalStreamFrameType(
      ActivationStatus outcome, boolean hasFinalText) {
    if (outcome == ActivationStatus.SUCCEEDED) {
      return FRAME_STREAM_END;
    }
    if (outcome == ActivationStatus.YIELDED) {
      return hasFinalText ? FRAME_STREAM_END : FRAME_STREAM_ABORT;
    }
    return FRAME_STREAM_ABORT;
  }

  /**
   * 规范化单批领取条数上限。
   *
   * @param requested 请求条数
   * @return 归一化后的条数（1 ~ {@value #MAX_CLAIM_ITEMS}）
   */
  public static int normalizeClaimMaxItems(int requested) {
    if (requested <= 0) {
      return DEFAULT_CLAIM_MAX_ITEMS;
    }
    return Math.min(requested, MAX_CLAIM_ITEMS);
  }

  /**
   * 生成 MCP {@code post_message} 未显式传 {@code clientMsgId} 时的自动去重键（R3）。
   *
   * <p>格式：{@code turn:{activationId}:{conversationId}:{sha256前16位}}。当实际 ID 使键超过 64
   * 字符时，压缩会话与激活的组合标识。
   *
   * @param activationId 当前 Activation ID
   * @param conversationId 目标会话 ID
   * @param markdown 消息正文
   * @return 确定性幂等键
   */
  public static String buildMcpPostMessageDedupKey(
      String activationId, String conversationId, String markdown) {
    String safeContent = markdown == null ? "" : markdown;
    String hash = sha256HexPrefix(safeContent, AUTO_DEDUP_HASH_HEX_LENGTH);
    String scope = activationId + ":" + conversationId;
    String key = "turn:" + scope + ":" + hash;
    // im_message_send_dedup.client_msg_id is varchar(64). Preserve existing short keys.
    return key.length() <= 64 ? key : "turn:" + sha256HexPrefix(scope, 40) + ":" + hash;
  }

  private static String sha256HexPrefix(String input, int hexLength) {
    try {
      MessageDigest digest = MessageDigest.getInstance("SHA-256");
      byte[] bytes = digest.digest(input.getBytes(StandardCharsets.UTF_8));
      StringBuilder sb = new StringBuilder(hexLength);
      for (byte b : bytes) {
        if (sb.length() >= hexLength) {
          break;
        }
        sb.append(String.format("%02x", b));
      }
      return sb.substring(0, Math.min(hexLength, sb.length()));
    } catch (NoSuchAlgorithmException ex) {
      throw new IllegalStateException("SHA-256 algorithm unavailable", ex);
    }
  }
}
