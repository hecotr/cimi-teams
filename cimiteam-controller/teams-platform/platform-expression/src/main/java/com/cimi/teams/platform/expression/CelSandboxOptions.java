package com.cimi.teams.platform.expression;

import dev.cel.common.types.CelType;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

/**
 * CEL 表达式安全沙箱配置选项（不可变）。
 *
 * <p>用于约束表达式最大长度、编译程序有界缓存容量以及允许访问的变量白名单（变量名与 {@link CelType} 类型映射），防止非法变量注入与内存泄漏。
 */
public final class CelSandboxOptions {

  /** 默认最大表达式字符长度。 */
  public static final int DEFAULT_MAX_EXPRESSION_LENGTH = 2048;

  /** 默认编译程序缓存最大容量。 */
  public static final int DEFAULT_MAX_CACHE_SIZE = 512;

  private final int maxExpressionLength;
  private final int maxCacheSize;
  private final Map<String, CelType> allowedVariables;

  private CelSandboxOptions(
      int maxExpressionLength, int maxCacheSize, Map<String, CelType> allowedVariables) {
    if (maxExpressionLength <= 0) {
      throw new IllegalArgumentException("maxExpressionLength must be > 0");
    }
    if (maxCacheSize <= 0) {
      throw new IllegalArgumentException("maxCacheSize must be > 0");
    }
    this.maxExpressionLength = maxExpressionLength;
    this.maxCacheSize = maxCacheSize;
    this.allowedVariables = Collections.unmodifiableMap(new LinkedHashMap<>(allowedVariables));
  }

  /**
   * 创建配置构建器。
   *
   * @return 新的 {@link Builder} 实例
   */
  public static Builder builder() {
    return new Builder();
  }

  /**
   * 获取允许的最大表达式长度。
   *
   * @return 最大字符数
   */
  public int maxExpressionLength() {
    return maxExpressionLength;
  }

  /**
   * 获取编译程序有界缓存最大容量。
   *
   * @return 最大缓存条目数
   */
  public int maxCacheSize() {
    return maxCacheSize;
  }

  /**
   * 获取不可变的变量白名单映射。
   *
   * @return 变量名到 CEL 类型的映射
   */
  public Map<String, CelType> allowedVariables() {
    return allowedVariables;
  }

  /** {@link CelSandboxOptions} 流式构建器。 */
  public static final class Builder {

    private int maxExpressionLength = DEFAULT_MAX_EXPRESSION_LENGTH;
    private int maxCacheSize = DEFAULT_MAX_CACHE_SIZE;
    private final Map<String, CelType> allowedVariables = new LinkedHashMap<>();

    private Builder() {}

    /**
     * 设置表达式最大允许长度（默认 {@value #DEFAULT_MAX_EXPRESSION_LENGTH}）。
     *
     * @param maxExpressionLength 最大字符长度，必须大于 0
     * @return 当前构建器
     */
    public Builder maxExpressionLength(int maxExpressionLength) {
      this.maxExpressionLength = maxExpressionLength;
      return this;
    }

    /**
     * 设置编译程序有界缓存最大容量（默认 {@value #DEFAULT_MAX_CACHE_SIZE}）。
     *
     * @param maxCacheSize 最大缓存容量，必须大于 0
     * @return 当前构建器
     */
    public Builder maxCacheSize(int maxCacheSize) {
      this.maxCacheSize = maxCacheSize;
      return this;
    }

    /**
     * 注册单个允许访问的白名单变量及其 CEL 类型。
     *
     * @param name 变量名，不能为空白
     * @param type 变量 CEL 类型，不能为空
     * @return 当前构建器
     */
    public Builder allowVariable(String name, CelType type) {
      if (name == null || name.isBlank()) {
        throw new IllegalArgumentException("variable name must not be blank");
      }
      Objects.requireNonNull(type, "variable CelType must not be null");
      this.allowedVariables.put(name, type);
      return this;
    }

    /**
     * 批量注册允许访问的白名单变量。
     *
     * @param variables 变量名与 CEL 类型映射，不能为空
     * @return 当前构建器
     */
    public Builder allowVariables(Map<String, CelType> variables) {
      Objects.requireNonNull(variables, "variables must not be null");
      for (Map.Entry<String, CelType> entry : variables.entrySet()) {
        allowVariable(entry.getKey(), entry.getValue());
      }
      return this;
    }

    /**
     * 构建不可变 {@link CelSandboxOptions}。
     *
     * @return 配置选项实例
     */
    public CelSandboxOptions build() {
      return new CelSandboxOptions(maxExpressionLength, maxCacheSize, allowedVariables);
    }
  }
}
