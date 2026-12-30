package com.cimi.teams.task.adapter;

import java.util.List;

/**
 * 提交成果请求体（{@code POST /api/v1/tasks/{id}:submit}）。
 *
 * @param artifactVersionIds 绑定的产物版本 ID 列表
 * @param note 提交说明
 * @param expectedVersion 乐观锁期望版本
 */
public record SubmitTaskRequest(
    List<String> artifactVersionIds, String note, Integer expectedVersion) {}
