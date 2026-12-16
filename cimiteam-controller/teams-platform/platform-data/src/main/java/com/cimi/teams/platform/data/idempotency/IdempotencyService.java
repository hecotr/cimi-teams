package com.cimi.teams.platform.data.idempotency;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import com.cimi.teams.platform.core.error.BizException;
import com.cimi.teams.platform.core.error.CommonErrorCode;
import com.cimi.teams.platform.data.handler.AuditMetaObjectHandler;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.HexFormat;
import java.util.Objects;
import java.util.Optional;
import org.springframework.dao.DuplicateKeyException;

/**
 * 平台通用幂等存储服务。
 *
 * <p>基于 {@code idempotency_record} 表及唯一索引 {@code (idem_key, principal_id) WHERE is_delete = 0}
 * 实现写接口幂等检查、占位、完成回写与结果回放。若同一幂等键被不同请求摘要复用，统一抛出 {@link CommonErrorCode#COMMON_4092}。
 */
public class IdempotencyService {

  /** 幂等记录默认有效期（24 小时，对齐 {@code phase1-api.md §0.4}）。 */
  public static final Duration DEFAULT_TTL = Duration.ofHours(24);

  /** 幂等键最大长度（128 字符，对齐 {@code phase1-api.md §0.4}）。 */
  public static final int MAX_KEY_LENGTH = 128;

  private static final String COL_IDEM_KEY = "idem_key";
  private static final String COL_PRINCIPAL_ID = "principal_id";
  private static final String COL_STATUS = "status";
  private static final String COL_RESPONSE_CODE = "response_code";
  private static final String COL_RESPONSE_BODY = "response_body";

  private final IdempotencyRecordMapper mapper;
  private final Clock clock;

  /**
   * 使用北京时间系统时钟构造幂等服务。
   *
   * @param mapper 幂等记录 Mapper
   */
  public IdempotencyService(IdempotencyRecordMapper mapper) {
    this(mapper, Clock.system(AuditMetaObjectHandler.BEIJING_ZONE));
  }

  /**
   * 使用自定义时钟构造幂等服务（便于单元测试）。
   *
   * @param mapper 幂等记录 Mapper
   * @param clock 时钟实例
   */
  public IdempotencyService(IdempotencyRecordMapper mapper, Clock clock) {
    this.mapper = Objects.requireNonNull(mapper, "mapper must not be null");
    this.clock = Objects.requireNonNull(clock, "clock must not be null");
  }

  /**
   * 计算请求内容摘要（SHA-256 64 位小写十六进制）。
   *
   * @param payload 请求原文，为空时按空字符串处理
   * @return 64 位小写十六进制摘要
   */
  public static String computeRequestHash(String payload) {
    String normalized = payload == null ? "" : payload;
    try {
      MessageDigest digest = MessageDigest.getInstance("SHA-256");
      byte[] hashed = digest.digest(normalized.getBytes(StandardCharsets.UTF_8));
      return HexFormat.of().formatHex(hashed);
    } catch (NoSuchAlgorithmException ex) {
      throw new IllegalStateException("SHA-256 algorithm is unavailable", ex);
    }
  }

  /**
   * 使用默认 24 小时有效期检查并占位幂等键。
   *
   * @param idemKey 幂等键
   * @param principalId 调用主体 ID
   * @param requestHash 请求体摘要
   * @return 幂等检查结果
   */
  public IdempotencyCheckResult checkAndAcquire(
      String idemKey, String principalId, String requestHash) {
    return checkAndAcquire(idemKey, principalId, requestHash, DEFAULT_TTL);
  }

  /**
   * 检查并占位幂等键。
   *
   * <ul>
   *   <li>若存在未过期记录且摘要不一致，抛出 {@link CommonErrorCode#COMMON_4092}；
   *   <li>若存在未过期且 {@code DONE} 的记录且摘要一致，返回 {@link IdempotencyCheckResult.Outcome#REPLAY}；
   *   <li>若存在未过期且 {@code PROCESSING} 的记录且摘要一致，返回 {@link
   *       IdempotencyCheckResult.Outcome#IN_PROGRESS}；
   *   <li>若不存在记录或记录已过期，则写入新的 {@code PROCESSING} 记录并返回 {@link
   *       IdempotencyCheckResult.Outcome#ACQUIRED}。
   * </ul>
   *
   * @param idemKey 幂等键（非空且长度不超过 128）
   * @param principalId 调用主体 ID（非空）
   * @param requestHash 请求体摘要（非空）
   * @param ttl 有效期（为空或非正数时使用 {@link #DEFAULT_TTL}）
   * @return 幂等检查结果
   */
  public IdempotencyCheckResult checkAndAcquire(
      String idemKey, String principalId, String requestHash, Duration ttl) {
    validateArguments(idemKey, principalId, requestHash);
    Duration effectiveTtl = (ttl == null || ttl.isZero() || ttl.isNegative()) ? DEFAULT_TTL : ttl;
    LocalDateTime now = LocalDateTime.now(clock);

    IdempotencyRecordEntity existing = selectByKey(idemKey, principalId);
    if (existing != null) {
      if (isExpired(existing, now)) {
        if (existing.getId() != null) {
          mapper.deleteById(existing.getId());
        }
      } else {
        return evaluateExisting(existing, requestHash);
      }
    }

    IdempotencyRecordEntity record = new IdempotencyRecordEntity();
    record.setIdemKey(idemKey);
    record.setPrincipalId(principalId);
    record.setRequestHash(requestHash);
    record.setStatus(IdempotencyStatus.PROCESSING.name());
    record.setExpiresAt(now.plus(effectiveTtl));

    try {
      mapper.insert(record);
      return IdempotencyCheckResult.acquired(record);
    } catch (DuplicateKeyException ex) {
      IdempotencyRecordEntity concurrent = selectByKey(idemKey, principalId);
      if (concurrent == null) {
        throw new BizException(CommonErrorCode.COMMON_4092, "幂等键冲突，请重试", null, ex);
      }
      return evaluateExisting(concurrent, requestHash);
    }
  }

  /**
   * 标记幂等记录执行完成并保存响应快照。
   *
   * @param idemKey 幂等键
   * @param principalId 调用主体 ID
   * @param responseCode HTTP 响应状态码
   * @param responseBody JSON 响应体
   */
  public void complete(String idemKey, String principalId, int responseCode, String responseBody) {
    UpdateWrapper<IdempotencyRecordEntity> wrapper =
        new UpdateWrapper<IdempotencyRecordEntity>()
            .eq(COL_IDEM_KEY, idemKey)
            .eq(COL_PRINCIPAL_ID, principalId)
            .set(COL_STATUS, IdempotencyStatus.DONE.name())
            .set(COL_RESPONSE_CODE, responseCode)
            .set(COL_RESPONSE_BODY, responseBody);
    mapper.update(null, wrapper);
  }

  /**
   * 在业务执行失败时释放 {@code PROCESSING} 占位记录，允许调用方安全重试。
   *
   * @param idemKey 幂等键
   * @param principalId 调用主体 ID
   */
  public void releaseOnFailure(String idemKey, String principalId) {
    QueryWrapper<IdempotencyRecordEntity> wrapper =
        new QueryWrapper<IdempotencyRecordEntity>()
            .eq(COL_IDEM_KEY, idemKey)
            .eq(COL_PRINCIPAL_ID, principalId)
            .eq(COL_STATUS, IdempotencyStatus.PROCESSING.name());
    mapper.delete(wrapper);
  }

  /**
   * 查询未过期的幂等记录。
   *
   * @param idemKey 幂等键
   * @param principalId 调用主体 ID
   * @return 未过期记录，若不存在或已过期返回 {@link Optional#empty()}
   */
  public Optional<IdempotencyRecordEntity> find(String idemKey, String principalId) {
    IdempotencyRecordEntity existing = selectByKey(idemKey, principalId);
    if (existing == null || isExpired(existing, LocalDateTime.now(clock))) {
      return Optional.empty();
    }
    return Optional.of(existing);
  }

  private IdempotencyRecordEntity selectByKey(String idemKey, String principalId) {
    QueryWrapper<IdempotencyRecordEntity> wrapper =
        new QueryWrapper<IdempotencyRecordEntity>()
            .eq(COL_IDEM_KEY, idemKey)
            .eq(COL_PRINCIPAL_ID, principalId);
    return mapper.selectOne(wrapper);
  }

  private IdempotencyCheckResult evaluateExisting(
      IdempotencyRecordEntity existing, String requestHash) {
    if (!Objects.equals(existing.getRequestHash(), requestHash)) {
      throw new BizException(CommonErrorCode.COMMON_4092, "幂等键已被不同请求使用");
    }
    if (IdempotencyStatus.DONE.name().equals(existing.getStatus())) {
      return IdempotencyCheckResult.replay(existing);
    }
    return IdempotencyCheckResult.inProgress(existing);
  }

  private static boolean isExpired(IdempotencyRecordEntity record, LocalDateTime now) {
    return record.getExpiresAt() != null && !record.getExpiresAt().isAfter(now);
  }

  private static void validateArguments(String idemKey, String principalId, String requestHash) {
    if (idemKey == null || idemKey.isBlank() || idemKey.length() > MAX_KEY_LENGTH) {
      throw new BizException(
          CommonErrorCode.COMMON_4000, "Idempotency-Key 不能为空且长度不能超过 " + MAX_KEY_LENGTH + " 字符");
    }
    if (principalId == null || principalId.isBlank()) {
      throw new BizException(CommonErrorCode.COMMON_4000, "调用主体标识不能为空");
    }
    if (requestHash == null || requestHash.isBlank()) {
      throw new BizException(CommonErrorCode.COMMON_4000, "请求摘要不能为空");
    }
  }
}
