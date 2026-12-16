package com.cimi.teams.agent.domain;

import com.cimi.teams.platform.core.error.BizException;
import com.cimi.teams.platform.core.error.CommonErrorCode;
import java.util.Map;

/**
 * Agent 领域规则校验工具类（纯 Java，零框架依赖）。
 *
 * <p>集中封装 Agent 定义字段长度与非空校验、参数摘要脱敏截断（2000 字上限）、模式提示长度校验以及乐观锁版本比对。
 */
public final class AgentDomainRules {

  /** Agent 名称最大长度（对齐 {@code agt_agent_definition.name varchar(64)}）。 */
  public static final int AGENT_NAME_MAX_LENGTH = 64;

  /** 模型标识最大长度（对齐 {@code agt_agent_definition_version.model varchar(128)}）。 */
  public static final int MODEL_MAX_LENGTH = 128;

  /** 变更说明最大长度（对齐 {@code agt_agent_definition_version.change_note varchar(256)}）。 */
  public static final int CHANGE_NOTE_MAX_LENGTH = 256;

  /** 参数摘要最大长度（对齐 {@code phase1-db-schema.md §5.5} 限长 2000 字）。 */
  public static final int ARGS_DIGEST_MAX_LENGTH = 2000;

  /** 规则匹配模式提示最大长度（对齐 {@code agt_permission_decision.pattern_hint varchar(512)}）。 */
  public static final int PATTERN_HINT_MAX_LENGTH = 512;

  /** 工具调用标题最大长度（对齐 {@code agt_permission_decision.tool_title varchar(256)}）。 */
  public static final int TOOL_TITLE_MAX_LENGTH = 256;

  private AgentDomainRules() {
    throw new UnsupportedOperationException("Utility class cannot be instantiated");
  }

  /**
   * 校验并规范化 Agent 定义名称。
   *
   * @param rawName 原始名称
   * @return 去除首尾空白后的名称
   * @throws BizException 名称为空或超长时抛出 {@link CommonErrorCode#COMMON_4000}
   */
  public static String validateName(String rawName) {
    if (rawName == null || rawName.isBlank()) {
      throw new BizException(CommonErrorCode.COMMON_4000, "Agent 名称不能为空");
    }
    String trimmed = rawName.trim();
    if (trimmed.length() > AGENT_NAME_MAX_LENGTH) {
      throw new BizException(
          CommonErrorCode.COMMON_4000, "Agent 名称长度不能超过 " + AGENT_NAME_MAX_LENGTH + " 字符");
    }
    return trimmed;
  }

  /**
   * 校验并规范化模型标识。
   *
   * @param rawModel 原始模型标识
   * @return 去除首尾空白后的模型标识
   * @throws BizException 模型为空或超长时抛出 {@link CommonErrorCode#COMMON_4000}
   */
  public static String validateModel(String rawModel) {
    if (rawModel == null || rawModel.isBlank()) {
      throw new BizException(CommonErrorCode.COMMON_4000, "模型标识不能为空");
    }
    String trimmed = rawModel.trim();
    if (trimmed.length() > MODEL_MAX_LENGTH) {
      throw new BizException(CommonErrorCode.COMMON_4000, "模型标识长度不能超过 " + MODEL_MAX_LENGTH + " 字符");
    }
    return trimmed;
  }

  /**
   * 校验角色指令非空。
   *
   * @param rawInstructions 角色指令
   * @return 去除首尾空白后的角色指令
   * @throws BizException 指令为空时抛出 {@link CommonErrorCode#COMMON_4000}
   */
  public static String validateInstructions(String rawInstructions) {
    if (rawInstructions == null || rawInstructions.isBlank()) {
      throw new BizException(CommonErrorCode.COMMON_4000, "Agent 角色指令不能为空");
    }
    return rawInstructions.trim();
  }

  /**
   * 校验变更说明长度。
   *
   * @param changeNote 变更说明（可为空）
   * @return 规范化后的变更说明或 {@code null}
   * @throws BizException 超长时抛出 {@link CommonErrorCode#COMMON_4000}
   */
  public static String validateChangeNote(String changeNote) {
    if (changeNote == null || changeNote.isBlank()) {
      return null;
    }
    String trimmed = changeNote.trim();
    if (trimmed.length() > CHANGE_NOTE_MAX_LENGTH) {
      throw new BizException(
          CommonErrorCode.COMMON_4000, "变更说明长度不能超过 " + CHANGE_NOTE_MAX_LENGTH + " 字符");
    }
    return trimmed;
  }

  /**
   * 截断参数摘要至最大允许长度（2000 字）。
   *
   * @param rawArgsDigest 原始参数摘要
   * @return 截断后的参数摘要，为空时返回 {@code null}
   */
  public static String truncateArgsDigest(String rawArgsDigest) {
    if (rawArgsDigest == null) {
      return null;
    }
    if (rawArgsDigest.length() <= ARGS_DIGEST_MAX_LENGTH) {
      return rawArgsDigest;
    }
    return rawArgsDigest.substring(0, ARGS_DIGEST_MAX_LENGTH);
  }

  /**
   * 截断工具标题至最大允许长度（256 字）。
   *
   * @param rawTitle 原始工具标题
   * @return 截断后的工具标题，为空时返回 {@code null}
   */
  public static String truncateToolTitle(String rawTitle) {
    if (rawTitle == null || rawTitle.isBlank()) {
      return null;
    }
    String trimmed = rawTitle.trim();
    if (trimmed.length() <= TOOL_TITLE_MAX_LENGTH) {
      return trimmed;
    }
    return trimmed.substring(0, TOOL_TITLE_MAX_LENGTH);
  }

  /**
   * 校验并规范化会话规则匹配模式提示（R21）。
   *
   * @param rawPatternHint 原始模式提示（可为空）
   * @return 规范化后的模式提示或 {@code null}
   * @throws BizException 超长时抛出 {@link CommonErrorCode#COMMON_4000}
   */
  public static String normalizePatternHint(String rawPatternHint) {
    if (rawPatternHint == null || rawPatternHint.isBlank()) {
      return null;
    }
    String trimmed = rawPatternHint.trim();
    if (trimmed.length() > PATTERN_HINT_MAX_LENGTH) {
      throw new BizException(
          CommonErrorCode.COMMON_4000, "匹配模式提示长度不能超过 " + PATTERN_HINT_MAX_LENGTH + " 字符");
    }
    return trimmed;
  }

  /**
   * 校验乐观锁期望版本号（当调用方显式传入 {@code expectedVersion} 时）。
   *
   * @param expectedVersion 请求携带的期望版本（可为空表示跳过预检）
   * @param currentVersion 数据库当前版本
   * @throws BizException 版本不一致时抛出 {@link CommonErrorCode#COMMON_4090}
   */
  public static void verifyExpectedVersion(Integer expectedVersion, Integer currentVersion) {
    if (expectedVersion == null) {
      return;
    }
    int actual = currentVersion == null ? 0 : currentVersion;
    if (!expectedVersion.equals(actual)) {
      throw new BizException(
          CommonErrorCode.COMMON_4090,
          "版本冲突，请刷新后重试",
          Map.of("currentVersion", actual, "expectedVersion", expectedVersion));
    }
  }
}
