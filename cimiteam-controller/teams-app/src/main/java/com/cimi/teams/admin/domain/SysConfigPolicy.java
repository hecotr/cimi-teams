package com.cimi.teams.admin.domain;

import com.cimi.teams.platform.core.error.BizException;
import com.cimi.teams.platform.core.error.CommonErrorCode;
import java.util.regex.Pattern;

/**
 * 系统配置领域校验与类型解析规则（纯 Java 领域类，禁止引入任何框架依赖）。
 *
 * <p>负责校验配置键格式、配置值与说明长度，并提供 JSON 标量整型安全解析能力。
 */
public final class SysConfigPolicy {

  /** 配置键最大长度（对齐 {@code sys_config.key varchar(128)}）。 */
  public static final int MAX_KEY_LENGTH = 128;

  /** 配置说明最大长度（对齐 {@code sys_config.description varchar(256)}）。 */
  public static final int MAX_DESCRIPTION_LENGTH = 256;

  /** 默认系统操作人标识。 */
  public static final String DEFAULT_OPERATOR = "system";

  private static final Pattern KEY_PATTERN = Pattern.compile("^[a-zA-Z0-9._-]+$");

  private SysConfigPolicy() {}

  /**
   * 校验并规范化配置键。
   *
   * @param rawKey 原始配置键
   * @return 去除首尾空白后的合法配置键
   * @throws BizException 配置键为空、超长或包含非法字符时抛出 {@code COMMON_4000}
   */
  public static String validateKey(String rawKey) {
    if (rawKey == null || rawKey.isBlank()) {
      throw new BizException(CommonErrorCode.COMMON_4000, "配置键不能为空");
    }
    String trimmed = rawKey.trim();
    if (trimmed.length() > MAX_KEY_LENGTH) {
      throw new BizException(CommonErrorCode.COMMON_4000, "配置键长度不能超过 " + MAX_KEY_LENGTH);
    }
    if (!KEY_PATTERN.matcher(trimmed).matches()) {
      throw new BizException(CommonErrorCode.COMMON_4000, "配置键仅允许字母、数字、点、下划线与短横线");
    }
    return trimmed;
  }

  /**
   * 校验并规范化配置值。
   *
   * @param rawValue 原始配置值字符串
   * @return 去除首尾空白后的非空配置值
   * @throws BizException 配置值为空时抛出 {@code COMMON_4000}
   */
  public static String validateValue(String rawValue) {
    if (rawValue == null || rawValue.isBlank()) {
      throw new BizException(CommonErrorCode.COMMON_4000, "配置值不能为空");
    }
    return rawValue.trim();
  }

  /**
   * 校验可选配置说明文本。
   *
   * @param rawDescription 原始说明文本
   * @return 规范化后的说明文本（允许 {@code null}）
   * @throws BizException 说明超长时抛出 {@code COMMON_4000}
   */
  public static String validateDescription(String rawDescription) {
    if (rawDescription == null) {
      return null;
    }
    String trimmed = rawDescription.trim();
    if (trimmed.length() > MAX_DESCRIPTION_LENGTH) {
      throw new BizException(CommonErrorCode.COMMON_4000, "配置说明长度不能超过 " + MAX_DESCRIPTION_LENGTH);
    }
    return trimmed;
  }

  /**
   * 规范化操作人标识。
   *
   * @param operatorId 原始操作人 ID
   * @return 非空操作人 ID，为空时回退为 {@link #DEFAULT_OPERATOR}
   */
  public static String normalizeOperator(String operatorId) {
    if (operatorId == null || operatorId.isBlank()) {
      return DEFAULT_OPERATOR;
    }
    return operatorId.trim();
  }

  /**
   * 将配置值字符串安全解析为整数；支持纯数字与带双引号的 JSON 字符串数字（如 {@code "1000"}）。
   *
   * @param rawValue 原始配置值
   * @param defaultValue 缺失或解析失败时的默认值
   * @return 解析后的整型值或默认值
   */
  public static int parseIntOrDefault(String rawValue, int defaultValue) {
    if (rawValue == null || rawValue.isBlank()) {
      return defaultValue;
    }
    String normalized = rawValue.trim();
    if (normalized.length() >= 2 && normalized.startsWith("\"") && normalized.endsWith("\"")) {
      normalized = normalized.substring(1, normalized.length() - 1).trim();
    }
    if (normalized.isEmpty()) {
      return defaultValue;
    }
    try {
      return Integer.parseInt(normalized);
    } catch (NumberFormatException ignored) {
      return defaultValue;
    }
  }
}
