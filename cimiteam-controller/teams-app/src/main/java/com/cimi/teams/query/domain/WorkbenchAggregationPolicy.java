package com.cimi.teams.query.domain;

import com.cimi.teams.platform.core.error.BizException;
import com.cimi.teams.platform.core.error.CommonErrorCode;
import com.cimi.teams.query.api.TaskBoardItemDto;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * 工作台只读聚合领域规则（纯 Java 领域类，禁止引入任何框架依赖）。
 *
 * <p>负责任务看板按状态分组、状态计数统计、成员活跃负载计算与 ID 去重规范化。
 */
public final class WorkbenchAggregationPolicy {

  /** 进行中任务状态常量。 */
  public static final String STATUS_IN_PROGRESS = "IN_PROGRESS";

  /** 阻塞中任务状态常量。 */
  public static final String STATUS_BLOCKED = "BLOCKED";

  /** 已完成任务状态常量。 */
  public static final String STATUS_DONE = "DONE";

  /** 已取消任务状态常量。 */
  public static final String STATUS_CANCELLED = "CANCELLED";

  /** 已失败任务状态常量。 */
  public static final String STATUS_FAILED = "FAILED";

  /** 未分类状态兜底值。 */
  public static final String STATUS_UNKNOWN = "UNKNOWN";

  private static final Set<String> TERMINAL_TASK_STATUSES =
      Set.of(STATUS_DONE, STATUS_CANCELLED, STATUS_FAILED, "COMPLETED");

  private WorkbenchAggregationPolicy() {}

  /**
   * 校验必填标识。
   *
   * @param value 原始值
   * @param fieldName 字段名称
   * @return 规范化后的非空标识
   */
  public static String requireId(String value, String fieldName) {
    if (value == null || value.isBlank()) {
      throw new BizException(CommonErrorCode.COMMON_4000, fieldName + "不能为空");
    }
    return value.trim();
  }

  /**
   * 合并多个候选 ID 集合并保持插入顺序去重，忽略空值与空白字符串。
   *
   * @param sources 候选 ID 集合列表
   * @return 去重后的有序 ID 列表
   */
  @SafeVarargs
  public static List<String> mergeDistinctIds(Collection<String>... sources) {
    Set<String> seen = new LinkedHashSet<>();
    if (sources != null) {
      for (Collection<String> source : sources) {
        if (source == null) {
          continue;
        }
        for (String id : source) {
          if (id != null && !id.isBlank()) {
            seen.add(id.trim());
          }
        }
      }
    }
    return List.copyOf(seen);
  }

  /**
   * 判断任务状态是否属于未终态（活跃占用成员精力）。
   *
   * @param status 任务状态
   * @return 未进入终态返回 {@code true}
   */
  public static boolean isActiveTaskStatus(String status) {
    if (status == null || status.isBlank()) {
      return false;
    }
    return !TERMINAL_TASK_STATUSES.contains(status.trim().toUpperCase(Locale.ROOT));
  }

  /**
   * 判断任务状态是否为已完成态。
   *
   * @param status 任务状态
   * @return 已完成返回 {@code true}
   */
  public static boolean isCompletedTaskStatus(String status) {
    if (status == null || status.isBlank()) {
      return false;
    }
    String upper = status.trim().toUpperCase(Locale.ROOT);
    return STATUS_DONE.equals(upper) || "COMPLETED".equals(upper);
  }

  /**
   * 将任务看板条目按状态分组，保持首次出现顺序。
   *
   * @param items 任务看板条目列表
   * @return 按状态分组的不可变映射
   */
  public static Map<String, List<TaskBoardItemDto>> groupTasksByStatus(
      List<TaskBoardItemDto> items) {
    if (items == null || items.isEmpty()) {
      return Map.of();
    }
    Map<String, List<TaskBoardItemDto>> grouped = new LinkedHashMap<>();
    for (TaskBoardItemDto item : items) {
      String statusKey = normalizeStatus(item.status());
      grouped.computeIfAbsent(statusKey, k -> new ArrayList<>()).add(item);
    }
    Map<String, List<TaskBoardItemDto>> immutable = new LinkedHashMap<>();
    for (Map.Entry<String, List<TaskBoardItemDto>> entry : grouped.entrySet()) {
      immutable.put(entry.getKey(), List.copyOf(entry.getValue()));
    }
    return Collections.unmodifiableMap(immutable);
  }

  /**
   * 根据按状态分组的任务看板计算各状态数量映射。
   *
   * @param board 按状态分组的任务看板
   * @return 状态计数映射
   */
  public static Map<String, Long> countTasksByStatus(Map<String, List<TaskBoardItemDto>> board) {
    if (board == null || board.isEmpty()) {
      return Map.of();
    }
    Map<String, Long> counts = new LinkedHashMap<>();
    for (Map.Entry<String, List<TaskBoardItemDto>> entry : board.entrySet()) {
      counts.put(entry.getKey(), (long) entry.getValue().size());
    }
    return Collections.unmodifiableMap(counts);
  }

  /**
   * 规范化任务状态字符串。
   *
   * @param status 原始状态
   * @return 大写状态编码，为空时返回 {@link #STATUS_UNKNOWN}
   */
  public static String normalizeStatus(String status) {
    if (status == null || status.isBlank()) {
      return STATUS_UNKNOWN;
    }
    return status.trim().toUpperCase(Locale.ROOT);
  }
}
