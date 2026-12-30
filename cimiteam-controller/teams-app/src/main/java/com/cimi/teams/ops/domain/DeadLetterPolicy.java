package com.cimi.teams.ops.domain;

import com.cimi.teams.platform.core.error.BizException;
import com.cimi.teams.platform.core.error.CommonErrorCode;

/** 死信记录与运维健康评估领域规则（纯 Java 领域类，禁止引入任何框架依赖）。 */
public final class DeadLetterPolicy {

  /** 消费者名称最大长度。 */
  public static final int MAX_CONSUMER_LENGTH = 64;

  /** Topic 名称最大长度。 */
  public static final int MAX_TOPIC_LENGTH = 128;

  /** 默认死信列表查询条数上限。 */
  public static final int DEFAULT_LIMIT = 50;

  /** 最大死信列表查询条数上限。 */
  public static final int MAX_LIMIT = 200;

  /** 健康状态：正常。 */
  public static final String HEALTH_STATUS_HEALTHY = "HEALTHY";

  /** 健康状态：降级（存在待处理死信积压）。 */
  public static final String HEALTH_STATUS_DEGRADED = "DEGRADED";

  /** 默认系统操作人标识。 */
  public static final String DEFAULT_OPERATOR = "system";

  private DeadLetterPolicy() {}

  /**
   * 校验非空字段及最大长度。
   *
   * @param value 原始值
   * @param fieldName 字段中文名
   * @param maxLength 最大允许长度
   * @return 规范化后的合法值
   */
  public static String validateRequiredText(String value, String fieldName, int maxLength) {
    if (value == null || value.isBlank()) {
      throw new BizException(CommonErrorCode.COMMON_4000, fieldName + "不能为空");
    }
    String trimmed = value.trim();
    if (trimmed.length() > maxLength) {
      throw new BizException(CommonErrorCode.COMMON_4000, fieldName + "长度不能超过 " + maxLength);
    }
    return trimmed;
  }

  /**
   * 校验分区号与位移号非负。
   *
   * @param partitionNo 分区号
   * @param offsetNo 位移号
   */
  public static void validateCoordinates(int partitionNo, long offsetNo) {
    if (partitionNo < 0) {
      throw new BizException(CommonErrorCode.COMMON_4000, "分区号不能为负数");
    }
    if (offsetNo < 0L) {
      throw new BizException(CommonErrorCode.COMMON_4000, "位移号不能为负数");
    }
  }

  /**
   * 规范化重试次数（至少为 1）。
   *
   * @param attempts 原始重试次数
   * @return 合法重试次数
   */
  public static int normalizeAttempts(Integer attempts) {
    if (attempts == null || attempts < 1) {
      return 1;
    }
    return attempts;
  }

  /**
   * 规范化列表查询上限。
   *
   * @param limit 请求上限
   * @return 裁剪到 {@code [1, 200]} 区间的有效上限
   */
  public static int normalizeLimit(Integer limit) {
    if (limit == null || limit <= 0) {
      return DEFAULT_LIMIT;
    }
    return Math.min(limit, MAX_LIMIT);
  }

  /**
   * 规范化操作人标识。
   *
   * @param operatorId 原始操作人 ID
   * @return 非空操作人 ID
   */
  public static String normalizeOperator(String operatorId) {
    if (operatorId == null || operatorId.isBlank()) {
      return DEFAULT_OPERATOR;
    }
    return operatorId.trim();
  }

  /**
   * 根据待处理死信数量评估运维健康状态（OPS-011 / OPS-012）。
   *
   * @param newDeadLetterCount 待处理死信数
   * @return {@code HEALTHY} 或 {@code DEGRADED}
   */
  public static String evaluateHealthStatus(long newDeadLetterCount) {
    return newDeadLetterCount > 0L ? HEALTH_STATUS_DEGRADED : HEALTH_STATUS_HEALTHY;
  }
}
