package com.cimi.teams.task.domain;

import com.cimi.teams.platform.core.error.BizException;
import com.cimi.teams.platform.core.error.CommonErrorCode;
import com.cimi.teams.platform.core.error.TeamsErrorCode;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 任务依赖无环图（DAG）领域校验与自动解锁计算器（纯 Java 领域服务）。
 *
 * <p>新增依赖边 {@code upstream -> downstream} 时通过 BFS 检环，若从 {@code downstream} 可沿已有依赖边到达 {@code
 * upstream}，则说明形成环路，抛出 {@link BizException}（{@link TeamsErrorCode#TASK_4221}）并在 {@code
 * details.cycle} 中给出完整环路节点列表。
 */
public final class TaskDependencyDagValidator {

  private static final String DETAIL_CYCLE = "cycle";

  private TaskDependencyDagValidator() {}

  /**
   * 依赖有向边（前置任务 {@code upstreamTaskId} 指向后置任务 {@code downstreamTaskId}）。
   *
   * @param upstreamTaskId 前置任务 ID
   * @param downstreamTaskId 后置任务 ID
   */
  public record DependencyEdge(String upstreamTaskId, String downstreamTaskId) {}

  /**
   * 校验新增依赖边 {@code (newUpstreamId -> newDownstreamId)} 后任务依赖图是否仍保持无环（DAG）。
   *
   * @param existingEdges 同一任务图内已有的全部依赖边
   * @param newUpstreamId 新增前置任务 ID
   * @param newDownstreamId 新增后置任务 ID
   * @throws BizException 若构成自环或环路，抛出 {@link TeamsErrorCode#TASK_4221}
   */
  public static void validateNoCycle(
      List<DependencyEdge> existingEdges, String newUpstreamId, String newDownstreamId) {
    if (newUpstreamId == null
        || newUpstreamId.isBlank()
        || newDownstreamId == null
        || newDownstreamId.isBlank()) {
      throw new BizException(CommonErrorCode.COMMON_4000, "依赖任务的上下游 ID 均不能为空");
    }
    if (newUpstreamId.equals(newDownstreamId)) {
      throw new BizException(
          TeamsErrorCode.TASK_4221,
          "任务不能依赖自身",
          Map.of(DETAIL_CYCLE, List.of(newUpstreamId, newDownstreamId)));
    }

    Map<String, List<String>> adjacency = new HashMap<>();
    if (existingEdges != null) {
      for (DependencyEdge edge : existingEdges) {
        adjacency
            .computeIfAbsent(edge.upstreamTaskId(), ignored -> new ArrayList<>())
            .add(edge.downstreamTaskId());
      }
    }

    // 检查从 newDownstreamId 出发是否可以到达 newUpstreamId
    Deque<String> queue = new ArrayDeque<>();
    Map<String, String> parentMap = new HashMap<>();
    Set<String> visited = new HashSet<>();

    queue.offer(newDownstreamId);
    visited.add(newDownstreamId);

    while (!queue.isEmpty()) {
      String current = queue.poll();
      for (String next : adjacency.getOrDefault(current, List.of())) {
        if (next.equals(newUpstreamId)) {
          List<String> cyclePath =
              buildCyclePath(newUpstreamId, newDownstreamId, current, parentMap);
          throw new BizException(
              TeamsErrorCode.TASK_4221, "添加依赖会形成循环依赖", Map.of(DETAIL_CYCLE, cyclePath));
        }
        if (visited.add(next)) {
          parentMap.put(next, current);
          queue.offer(next);
        }
      }
    }
  }

  /**
   * 当指定前置任务完成（{@link TaskStatus#COMPLETED}）时，计算所有满足自动解锁条件的下游任务 ID（TK-033）。
   *
   * <p>满足自动解锁条件的下游任务须同时符合：
   *
   * <ol>
   *   <li>直接依赖 {@code completedTaskId}；
   *   <li>当前状态为 {@link TaskStatus#BLOCKED}；
   *   <li>其全部前置上游任务均已处于 {@link TaskStatus#COMPLETED} 状态。
   * </ol>
   *
   * @param completedTaskId 刚完成的上游任务 ID
   * @param allEdges 同一任务图内全部依赖边
   * @param taskStatuses 同一任务图内各任务当前状态映射
   * @return 可自动从 {@code BLOCKED} 解锁为 {@code READY} 的下游任务 ID 列表
   */
  public static List<String> findUnlockableDownstreams(
      String completedTaskId, List<DependencyEdge> allEdges, Map<String, TaskStatus> taskStatuses) {
    if (completedTaskId == null || allEdges == null || allEdges.isEmpty() || taskStatuses == null) {
      return List.of();
    }

    Set<String> directDownstreams = new LinkedHashSet<>();
    Map<String, List<String>> upstreamsByDownstream = new HashMap<>();
    for (DependencyEdge edge : allEdges) {
      upstreamsByDownstream
          .computeIfAbsent(edge.downstreamTaskId(), ignored -> new ArrayList<>())
          .add(edge.upstreamTaskId());
      if (completedTaskId.equals(edge.upstreamTaskId())) {
        directDownstreams.add(edge.downstreamTaskId());
      }
    }

    List<String> unlockable = new ArrayList<>();
    for (String downstreamId : directDownstreams) {
      if (taskStatuses.get(downstreamId) != TaskStatus.BLOCKED) {
        continue;
      }
      List<String> requiredUpstreams = upstreamsByDownstream.getOrDefault(downstreamId, List.of());
      boolean allCompleted = true;
      for (String upstreamId : requiredUpstreams) {
        if (taskStatuses.get(upstreamId) != TaskStatus.COMPLETED) {
          allCompleted = false;
          break;
        }
      }
      if (allCompleted) {
        unlockable.add(downstreamId);
      }
    }
    return unlockable;
  }

  private static List<String> buildCyclePath(
      String newUpstreamId,
      String newDownstreamId,
      String reachedFrom,
      Map<String, String> parentMap) {
    List<String> forward = new ArrayList<>();
    String cursor = reachedFrom;
    while (cursor != null) {
      forward.add(cursor);
      if (cursor.equals(newDownstreamId)) {
        break;
      }
      cursor = parentMap.get(cursor);
    }
    Collections.reverse(forward);

    List<String> cycle = new ArrayList<>(forward.size() + 2);
    cycle.add(newUpstreamId);
    cycle.addAll(forward);
    cycle.add(newUpstreamId);
    return cycle;
  }
}
