package com.cimi.teams.budget.domain;

import com.cimi.teams.budget.api.UsageSummaryDto;
import com.cimi.teams.platform.core.error.BizException;
import com.cimi.teams.platform.core.error.CommonErrorCode;
import java.util.List;

/**
 * 预算与用量账本纯领域规则（零框架依赖，覆盖 BG-003 / BG-004 / R7）。
 *
 * <p>负责校验记账参数非负性与 R7 {@code activeExecMs <= durationMs} 约束，并执行纯内存维度的用量汇总计算。
 */
public final class BudgetPolicy {

  /** 团队维度汇总标识。 */
  public static final String SCOPE_TEAM = "TEAM";

  /** 根任务维度汇总标识。 */
  public static final String SCOPE_TASK = "TASK";

  /** 通用 ID 最大长度。 */
  public static final int MAX_ID_LENGTH = 64;

  /** 模型名称最大长度。 */
  public static final int MAX_MODEL_LENGTH = 128;

  private BudgetPolicy() {}

  /**
   * 校验团队 ID 非空且长度不超限。
   *
   * @param teamId 团队 ID
   * @return 规范化后的团队 ID
   */
  public static String validateTeamId(String teamId) {
    return validateRequiredText(teamId, "团队 ID", MAX_ID_LENGTH);
  }

  /**
   * 校验根任务 ID 非空且长度不超限。
   *
   * @param rootTaskId 根任务 ID
   * @return 规范化后的根任务 ID
   */
  public static String validateRootTaskId(String rootTaskId) {
    return validateRequiredText(rootTaskId, "根任务 ID", MAX_ID_LENGTH);
  }

  /**
   * 校验 Token 数值非负。
   *
   * @param tokens Token 数量
   * @param fieldLabel 字段中文名
   * @return 校验通过的 Token 数量
   */
  public static long validateNonNegativeTokens(long tokens, String fieldLabel) {
    if (tokens < 0L) {
      throw new BizException(CommonErrorCode.COMMON_4000, fieldLabel + "不能为负数");
    }
    return tokens;
  }

  /**
   * 校验耗时与活跃执行时长（R7）：两者均须非负，且同时提供时 {@code activeExecMs <= durationMs}。
   *
   * @param durationMs 总耗时（毫秒，可空）
   * @param activeExecMs 活跃执行时长（毫秒，可空）
   */
  public static void validateDurations(Long durationMs, Long activeExecMs) {
    if (durationMs != null && durationMs < 0L) {
      throw new BizException(CommonErrorCode.COMMON_4000, "总耗时 durationMs 不能为负数");
    }
    if (activeExecMs != null && activeExecMs < 0L) {
      throw new BizException(CommonErrorCode.COMMON_4000, "活跃执行时长 activeExecMs 不能为负数");
    }
    if (durationMs != null && activeExecMs != null && activeExecMs > durationMs) {
      throw new BizException(CommonErrorCode.COMMON_4000, "活跃执行时长 activeExecMs 不能大于总耗时 durationMs");
    }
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

  /**
   * 汇总一组用量快照为 {@link UsageSummaryDto}。
   *
   * @param scopeType 汇总维度（{@code TEAM} 或 {@code TASK}）
   * @param scopeId 汇总实体 ID
   * @param snapshots 用量快照列表
   * @return 汇总结果 DTO
   */
  public static UsageSummaryDto aggregate(
      String scopeType, String scopeId, List<UsageSnapshot> snapshots) {
    long recordCount = 0L;
    long turnCount = 0L;
    long summaryCount = 0L;
    long totalInputTokens = 0L;
    long totalOutputTokens = 0L;
    long totalDurationMs = 0L;
    long totalActiveExecMs = 0L;

    if (snapshots != null) {
      for (UsageSnapshot snapshot : snapshots) {
        if (snapshot == null) {
          continue;
        }
        recordCount++;
        if (snapshot.kind() == UsageKind.TURN) {
          turnCount++;
        } else if (snapshot.kind() == UsageKind.SUMMARY) {
          summaryCount++;
        }
        totalInputTokens += snapshot.inputTokens();
        totalOutputTokens += snapshot.outputTokens();
        if (snapshot.durationMs() != null) {
          totalDurationMs += snapshot.durationMs();
        }
        if (snapshot.activeExecMs() != null) {
          totalActiveExecMs += snapshot.activeExecMs();
        }
      }
    }

    return new UsageSummaryDto(
        scopeType,
        scopeId,
        recordCount,
        turnCount,
        summaryCount,
        totalInputTokens,
        totalOutputTokens,
        totalInputTokens + totalOutputTokens,
        totalDurationMs,
        totalActiveExecMs);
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
