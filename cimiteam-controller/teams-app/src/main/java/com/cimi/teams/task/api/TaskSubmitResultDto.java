package com.cimi.teams.task.api;

import java.util.List;

/**
 * 任务提交成果响应 DTO（TK-043）。
 *
 * @param task 更新后的任务详情
 * @param artifactVersionIds 本次提交绑定的产物版本 ID 列表
 * @param note 提交说明
 * @param todoId 人工验收待办 ID（{@code SELF} 模式下为 {@code null}）
 */
public record TaskSubmitResultDto(
    TaskDto task, List<String> artifactVersionIds, String note, String todoId) {}
