package com.cimi.teams.ops.api;

import java.util.List;

/**
 * 运维与可观测模块对外门面契约（{@code ops.api}，OPS-005 / OPS-006 / OPS-011 / OPS-012）。
 *
 * <p>供消息消费异常兜底链路与管理后台查询死信记录、标记死信已解决以及汇总运维健康状态。
 */
public interface OpsFacade {

  /**
   * 幂等记录一条消费死信（按 {@code (topic, partition_no, offset_no)} 去重，重复落库时递增重试次数并刷新错误信息）。
   *
   * @param command 死信记录命令
   * @return 持久化后的死信 DTO
   */
  DeadLetterDto recordDeadLetter(RecordDeadLetterCommand command);

  /**
   * 按可选状态与 Topic 查询死信列表（按创建时间倒序）。
   *
   * @param status 可选状态筛选（{@code NEW} / {@code RESOLVED} / {@code REPLAYED} / {@code IGNORED}）
   * @param topic 可选 Kafka Topic 筛选
   * @param limit 可选返回条数上限（默认 50，最大 200）
   * @return 死信记录列表
   */
  List<DeadLetterDto> listDeadLetters(String status, String topic, Integer limit);

  /**
   * 将指定死信记录标记为已解决（默认终态 {@code RESOLVED}，亦支持 {@code REPLAYED} 或 {@code IGNORED}）。
   *
   * @param deadLetterId 死信主键 ID
   * @param resolutionStatus 可选终态（为空时默认 {@code RESOLVED}）
   * @param operatorId 处理人 ID
   * @return 更新后的死信 DTO
   */
  DeadLetterDto markDeadLetterResolved(
      String deadLetterId, String resolutionStatus, String operatorId);

  /**
   * 将指定死信记录标记为已解决（默认终态 {@code RESOLVED}）。
   *
   * @param deadLetterId 死信主键 ID
   * @param operatorId 处理人 ID
   * @return 更新后的死信 DTO
   */
  default DeadLetterDto markDeadLetterResolved(String deadLetterId, String operatorId) {
    return markDeadLetterResolved(deadLetterId, null, operatorId);
  }

  /**
   * 汇总当前运维健康状态与死信分布计数（OPS-011 / OPS-012）。
   *
   * @return 运维健康摘要 DTO
   */
  OpsHealthSummaryDto getHealthSummary();
}
