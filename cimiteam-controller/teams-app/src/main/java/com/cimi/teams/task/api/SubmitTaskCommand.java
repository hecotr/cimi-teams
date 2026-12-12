package com.cimi.teams.task.api;

import java.util.List;

/**
 * 提交任务成果命令（TK-043）。
 *
 * @param artifactVersionIds 绑定的产物版本 ID 列表（{@code MANUAL} 模式必填）
 * @param note 提交说明（可选）
 * @param expectedVersion 乐观锁期望版本号（可选）
 * @param operatorId 操作人 ID
 */
public record SubmitTaskCommand(
    List<String> artifactVersionIds, String note, Integer expectedVersion, String operatorId) {}
