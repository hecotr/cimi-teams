package com.cimi.teams.project.adapter;

import jakarta.validation.constraints.Size;

/**
 * 更新项目信息 HTTP 请求体（{@code PATCH /api/v1/projects/{id}}）。
 *
 * @param name 新项目名称（可选）
 * @param description 新项目描述（可选）
 * @param discoverable 是否允许组织内非成员检索并申请加入（未提供时不改变）
 * @param expectedVersion 乐观锁预期版本号（可选）
 */
public record UpdateProjectRequest(
    @Size(max = 128, message = "项目名称长度不能超过 128") String name,
    @Size(max = 2000, message = "项目描述长度不能超过 2000") String description,
    Integer expectedVersion,
    Boolean discoverable) {}
