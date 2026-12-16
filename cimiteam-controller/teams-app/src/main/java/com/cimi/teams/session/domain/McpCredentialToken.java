package com.cimi.teams.session.domain;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.Base64;
import java.util.Objects;

/**
 * MCP 短期凭证与成员会话游标领域工具类（纯 Java，无框架依赖）。
 *
 * <p>封装高熵随机令牌生成、SHA-256 哈希摘要、常量时间哈希比对、TTL 区间与过期校验、R24 Worker 持有者绑定校验以及 R19 {@code consumed_seq}
 * 单调推进判定。
 */
public final class McpCredentialToken {

  /** MCP 凭证原始令牌前缀。 */
  public static final String TOKEN_PREFIX = "cimi_mcp_";

  /** 默认凭证有效期（2 小时）。 */
  public static final Duration DEFAULT_TTL = Duration.ofHours(2);

  /** 允许的最小凭证有效期（1 秒）。 */
  public static final Duration MIN_TTL = Duration.ofSeconds(1);

  /** 允许的最大凭证有效期（24 小时）。 */
  public static final Duration MAX_TTL = Duration.ofHours(24);

  /** 高熵随机字节长度（32 字节 = 256 bit）。 */
  private static final int RANDOM_BYTE_LENGTH = 32;

  private static final String HASH_ALGORITHM = "SHA-256";
  private static final char[] HEX_CHARS = "0123456789abcdef".toCharArray();
  private static final SecureRandom SECURE_RANDOM = new SecureRandom();

  private McpCredentialToken() {}

  /**
   * 生成 256-bit 高熵随机 MCP 原始令牌（仅签发时返回一次，绝不落库明文）。
   *
   * @return 带前缀的 URL 安全随机令牌
   */
  public static String generateRawToken() {
    byte[] randomBytes = new byte[RANDOM_BYTE_LENGTH];
    SECURE_RANDOM.nextBytes(randomBytes);
    String encoded = Base64.getUrlEncoder().withoutPadding().encodeToString(randomBytes);
    return TOKEN_PREFIX + encoded;
  }

  /**
   * 计算原始令牌的小写十六进制 SHA-256 哈希值（64 位字符）。
   *
   * @param rawToken 原始 MCP 令牌
   * @return 小写十六进制 SHA-256 摘要
   * @throws IllegalArgumentException 令牌为空或空白时抛出
   */
  public static String sha256Hex(String rawToken) {
    if (rawToken == null || rawToken.isBlank()) {
      throw new IllegalArgumentException("rawToken must not be blank");
    }
    try {
      MessageDigest digest = MessageDigest.getInstance(HASH_ALGORITHM);
      byte[] hashed = digest.digest(rawToken.getBytes(StandardCharsets.UTF_8));
      return toHexLower(hashed);
    } catch (NoSuchAlgorithmException ex) {
      throw new IllegalStateException("SHA-256 algorithm unavailable in JVM", ex);
    }
  }

  /**
   * 使用常量时间比对两个哈希摘要，防止时序侧信道攻击。
   *
   * @param expectedHash 期望哈希
   * @param actualHash 实际哈希
   * @return 均非空且字节完全一致时返回 {@code true}
   */
  public static boolean constantTimeEqualsHash(String expectedHash, String actualHash) {
    if (expectedHash == null || actualHash == null) {
      return false;
    }
    byte[] expectedBytes = expectedHash.getBytes(StandardCharsets.UTF_8);
    byte[] actualBytes = actualHash.getBytes(StandardCharsets.UTF_8);
    return MessageDigest.isEqual(expectedBytes, actualBytes);
  }

  /**
   * 解析并校验凭证 TTL；入参为 {@code null} 时回退至 {@link #DEFAULT_TTL}。
   *
   * @param ttl 请求有效期
   * @return 校验通过的有效期
   * @throws IllegalArgumentException 有效期小于 {@link #MIN_TTL} 或超过 {@link #MAX_TTL} 时抛出
   */
  public static Duration resolveTtl(Duration ttl) {
    if (ttl == null) {
      return DEFAULT_TTL;
    }
    if (ttl.compareTo(MIN_TTL) < 0 || ttl.compareTo(MAX_TTL) > 0) {
      throw new IllegalArgumentException(
          "MCP credential ttl must be between " + MIN_TTL + " and " + MAX_TTL);
    }
    return ttl;
  }

  /**
   * 判断凭证在给定时刻是否已过期。
   *
   * <p>优先依据 {@code expiresAt} 判断；当历史数据 {@code expiresAt} 为空时，按 {@code issuedAt + DEFAULT_TTL} 回落判断。
   *
   * @param expiresAt 过期时间
   * @param issuedAt 签发时间
   * @param now 当前时间
   * @return 已过期或时间信息缺失时返回 {@code true}
   */
  public static boolean isExpired(
      LocalDateTime expiresAt, LocalDateTime issuedAt, LocalDateTime now) {
    Objects.requireNonNull(now, "now must not be null");
    LocalDateTime effectiveExpiry = expiresAt;
    if (effectiveExpiry == null && issuedAt != null) {
      effectiveExpiry = issuedAt.plus(DEFAULT_TTL);
    }
    if (effectiveExpiry == null) {
      return true;
    }
    return !now.isBefore(effectiveExpiry);
  }

  /**
   * 判断凭证是否已被吊销。
   *
   * @param revokedAt 吊销时间
   * @return 已吊销返回 {@code true}
   */
  public static boolean isRevoked(LocalDateTime revokedAt) {
    return revokedAt != null;
  }

  /**
   * 校验 R24 Worker 持有者绑定关系：{@code mb_lease.holder_worker_id = credential_worker_id}。
   *
   * @param credentialWorkerId 凭证签发时绑定的 Worker ID
   * @param expectedHolderWorkerId 当前租约持有者 Worker ID
   * @return 两者均非空白且完全相等时返回 {@code true}
   */
  public static boolean isWorkerBound(String credentialWorkerId, String expectedHolderWorkerId) {
    if (credentialWorkerId == null
        || credentialWorkerId.isBlank()
        || expectedHolderWorkerId == null
        || expectedHolderWorkerId.isBlank()) {
      return false;
    }
    return credentialWorkerId.equals(expectedHolderWorkerId);
  }

  /**
   * 判断 R19 {@code consumed_seq} 是否允许推进（仅允许严格单调递增且非负）。
   *
   * @param currentSeq 当前已消费序号
   * @param newSeq 目标新序号
   * @return 当 {@code newSeq >= 0 && newSeq > currentSeq} 时返回 {@code true}
   */
  public static boolean canAdvanceConsumedSeq(long currentSeq, long newSeq) {
    return newSeq >= 0L && newSeq > currentSeq;
  }

  private static String toHexLower(byte[] bytes) {
    char[] chars = new char[bytes.length * 2];
    for (int i = 0; i < bytes.length; i++) {
      int unsigned = bytes[i] & 0xFF;
      chars[i * 2] = HEX_CHARS[unsigned >>> 4];
      chars[i * 2 + 1] = HEX_CHARS[unsigned & 0x0F];
    }
    return new String(chars);
  }
}
