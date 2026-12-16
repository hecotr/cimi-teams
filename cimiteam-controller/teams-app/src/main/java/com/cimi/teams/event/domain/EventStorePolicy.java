package com.cimi.teams.event.domain;

import com.cimi.teams.platform.core.error.BizException;
import com.cimi.teams.platform.core.error.CommonErrorCode;

/**
 * 领域事件存储纯领域校验规则（零框架依赖）。
 *
 * <p>集中定义事件字段长度、默认 Schema 版本、默认 JSON 载荷及查询条数上下界。
 */
public final class EventStorePolicy {

  /** 默认事件 Schema 版本。 */
  public static final int DEFAULT_SCHEMA_VERSION = 1;

  /** 默认查询事件条数上限。 */
  public static final int DEFAULT_LIMIT = 50;

  /** 单次查询事件最大条数上限。 */
  public static final int MAX_LIMIT = 200;

  /** 空事件载荷默认 JSON 对象。 */
  public static final String DEFAULT_PAYLOAD = "{}";

  /** 事件类型最大长度。 */
  public static final int MAX_TYPE_LENGTH = 64;

  /** 聚合根类型最大长度。 */
  public static final int MAX_AGGREGATE_TYPE_LENGTH = 32;

  /** 通用 ID 最大长度。 */
  public static final int MAX_ID_LENGTH = 64;

  /** 操作者类型最大长度。 */
  public static final int MAX_ACTOR_TYPE_LENGTH = 16;

  private EventStorePolicy() {}

  /**
   * 校验事件类型非空且不超长。
   *
   * @param type 事件类型
   * @return 规范化后的事件类型
   */
  public static String validateType(String type) {
    return validateRequiredText(type, "事件类型", MAX_TYPE_LENGTH);
  }

  /**
   * 校验聚合根类型非空且不超长。
   *
   * @param aggregateType 聚合根类型
   * @return 规范化后的聚合根类型
   */
  public static String validateAggregateType(String aggregateType) {
    return validateRequiredText(aggregateType, "聚合根类型", MAX_AGGREGATE_TYPE_LENGTH);
  }

  /**
   * 校验聚合根 ID 非空且不超长。
   *
   * @param aggregateId 聚合根 ID
   * @return 规范化后的聚合根 ID
   */
  public static String validateAggregateId(String aggregateId) {
    return validateRequiredText(aggregateId, "聚合根 ID", MAX_ID_LENGTH);
  }

  /**
   * 校验查询团队 ID 非空且不超长。
   *
   * @param teamId 团队 ID
   * @return 规范化后的团队 ID
   */
  public static String validateTeamId(String teamId) {
    return validateRequiredText(teamId, "团队 ID", MAX_ID_LENGTH);
  }

  /**
   * 规范化事件 Schema 版本号：为空时取 {@link #DEFAULT_SCHEMA_VERSION}，小于 1 时抛出参数错误。
   *
   * @param schemaVersion 原始版本号
   * @return 规范化后的版本号
   */
  public static int normalizeSchemaVersion(Integer schemaVersion) {
    if (schemaVersion == null) {
      return DEFAULT_SCHEMA_VERSION;
    }
    if (schemaVersion < DEFAULT_SCHEMA_VERSION) {
      throw new BizException(CommonErrorCode.COMMON_4000, "事件 schemaVersion 必须大于等于 1");
    }
    return schemaVersion;
  }

  /**
   * 规范化事件 JSON 载荷：为空或空白时返回 {@code "{}"}。
   *
   * @param payload 原始载荷
   * @return 规范化后的 JSON 载荷
   */
  public static String normalizePayload(String payload) {
    if (payload == null || payload.isBlank()) {
      return DEFAULT_PAYLOAD;
    }
    return payload.trim();
  }

  /**
   * 规范化查询条数上限：非正数时取 {@link #DEFAULT_LIMIT}，超过 {@link #MAX_LIMIT} 时截断。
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
