package com.cimi.teams.platform.expression;

import com.cimi.teams.platform.core.error.BizException;
import com.cimi.teams.platform.core.error.CommonErrorCode;
import dev.cel.common.CelAbstractSyntaxTree;
import dev.cel.common.CelValidationException;
import dev.cel.common.CelValidationResult;
import dev.cel.common.types.CelType;
import dev.cel.compiler.CelCompiler;
import dev.cel.compiler.CelCompilerBuilder;
import dev.cel.compiler.CelCompilerFactory;
import dev.cel.parser.CelStandardMacro;
import dev.cel.runtime.CelEvaluationException;
import dev.cel.runtime.CelRuntime;
import dev.cel.runtime.CelRuntimeFactory;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * 基于 {@code dev.cel:cel} 的安全沙箱表达式求值器。
 *
 * <p>核心安全与性能保障：
 *
 * <ul>
 *   <li>长度限制：拒绝超过 {@link CelSandboxOptions#maxExpressionLength()} 的表达式；
 *   <li>变量白名单：编译期仅声明白名单变量，运行期同步校验传入变量键集合，阻断未授权变量注入；
 *   <li>有界编译缓存：采用线程安全 LRU 缓存已编译的 {@link CelRuntime.Program}，避免重复解析与内存泄漏；
 *   <li>统一异常契约：所有非法表达式、未授权变量或返回类型不匹配均抛出 {@link BizException}。
 * </ul>
 */
public final class CelExpressionEvaluator {

  private static final float CACHE_LOAD_FACTOR = 0.75F;
  private static final int INITIAL_CACHE_CAPACITY = 16;

  private final CelSandboxOptions options;
  private final Set<String> allowedVariableNames;
  private final CelCompiler compiler;
  private final CelRuntime runtime;
  private final Map<String, CelRuntime.Program> programCache;

  /**
   * 使用指定沙箱配置构造 CEL 求值器。
   *
   * @param options 沙箱配置选项，不能为空
   */
  public CelExpressionEvaluator(CelSandboxOptions options) {
    this.options = Objects.requireNonNull(options, "options must not be null");
    this.allowedVariableNames = options.allowedVariables().keySet();

    CelCompilerBuilder compilerBuilder =
        CelCompilerFactory.standardCelCompilerBuilder()
            .setStandardMacros(CelStandardMacro.STANDARD_MACROS);
    for (Map.Entry<String, CelType> entry : options.allowedVariables().entrySet()) {
      compilerBuilder.addVar(entry.getKey(), entry.getValue());
    }
    this.compiler = compilerBuilder.build();
    this.runtime = CelRuntimeFactory.plannerRuntimeBuilder().build();

    int maxEntries = options.maxCacheSize();
    int initialCapacity = Math.min(INITIAL_CACHE_CAPACITY, maxEntries);
    this.programCache =
        Collections.synchronizedMap(
            new LinkedHashMap<>(initialCapacity, CACHE_LOAD_FACTOR, true) {
              @Override
              protected boolean removeEldestEntry(Map.Entry<String, CelRuntime.Program> eldest) {
                return size() > maxEntries;
              }
            });
  }

  /**
   * 对表达式求值并要求结果为布尔类型。
   *
   * @param expression CEL 表达式字符串
   * @param variables 运行时变量映射（可为 {@code null}，键必须全部在白名单内）
   * @return 布尔求值结果
   * @throws BizException 当表达式非法、变量越权、求值失败或返回值不是布尔类型时抛出
   */
  public boolean evaluateBoolean(String expression, Map<String, Object> variables) {
    Object result = evaluate(expression, variables);
    if (result instanceof Boolean boolResult) {
      return boolResult;
    }
    String actualType = result == null ? "null" : result.getClass().getSimpleName();
    throw new BizException(
        CommonErrorCode.COMMON_4221, String.format("CEL 表达式返回值不是布尔类型，实际类型: %s", actualType));
  }

  /**
   * 对表达式求值并返回原始结果对象。
   *
   * @param expression CEL 表达式字符串
   * @param variables 运行时变量映射（可为 {@code null}，键必须全部在白名单内）
   * @return 求值结果对象
   * @throws BizException 当表达式非法、变量越权或求值失败时抛出
   */
  public Object evaluate(String expression, Map<String, Object> variables) {
    validateExpression(expression);
    Map<String, Object> safeVariables = validateVariables(variables);
    CelRuntime.Program program = getOrCompileProgram(expression);
    try {
      return program.eval(safeVariables);
    } catch (CelEvaluationException ex) {
      throw new BizException(
          CommonErrorCode.COMMON_4221, "CEL 表达式求值失败: " + ex.getMessage(), null, ex);
    }
  }

  /**
   * 获取当前编译缓存中的程序条目数（供监控与测试验证有界性）。
   *
   * @return 当前缓存条目数
   */
  public int cacheSize() {
    return programCache.size();
  }

  private void validateExpression(String expression) {
    if (expression == null || expression.isBlank()) {
      throw new BizException(CommonErrorCode.COMMON_4000, "CEL 表达式不能为空");
    }
    if (expression.length() > options.maxExpressionLength()) {
      throw new BizException(
          CommonErrorCode.COMMON_4000,
          String.format(
              "CEL 表达式长度超过上限（当前 %d，上限 %d）", expression.length(), options.maxExpressionLength()));
    }
  }

  private Map<String, Object> validateVariables(Map<String, Object> variables) {
    if (variables == null || variables.isEmpty()) {
      return Collections.emptyMap();
    }
    for (String key : variables.keySet()) {
      if (key == null || !allowedVariableNames.contains(key)) {
        throw new BizException(CommonErrorCode.COMMON_4000, "CEL 表达式包含未在白名单中的变量: " + key);
      }
    }
    return variables;
  }

  private CelRuntime.Program getOrCompileProgram(String expression) {
    CelRuntime.Program cached = programCache.get(expression);
    if (cached != null) {
      return cached;
    }
    CelRuntime.Program compiled = compileProgram(expression);
    programCache.put(expression, compiled);
    return compiled;
  }

  private CelRuntime.Program compileProgram(String expression) {
    CelValidationResult validationResult = compiler.compile(expression);
    if (validationResult.hasError()) {
      throw new BizException(
          CommonErrorCode.COMMON_4221, "CEL 表达式编译失败: " + validationResult.getErrorString());
    }
    try {
      CelAbstractSyntaxTree ast = validationResult.getAst();
      return runtime.createProgram(ast);
    } catch (CelValidationException | CelEvaluationException ex) {
      throw new BizException(
          CommonErrorCode.COMMON_4221, "CEL 表达式编译失败: " + ex.getMessage(), null, ex);
    }
  }
}
