package com.cimi.teams.project.adapter;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * 新建项目 HTTP 请求体（{@code POST /api/v1/projects}）。
 *
 * @param code 项目编码
 * @param name 项目名称
 * @param description 项目描述（可选）
 * @param externalRef 外部系统引用（可选）
 */
public record CreateProjectRequest(
    @NotBlank(message = "项目编码不能为空") @Size(min = 2, max = 32, message = "项目编码长度需在 2~32 之间")
        String code,
    @NotBlank(message = "项目名称不能为空") @Size(max = 128, message = "项目名称长度不能超过 128") String name,
    @Size(max = 2000, message = "项目描述长度不能超过 2000") String description,
    @Size(max = 128, message = "外部引用长度不能超过 128") String externalRef) {}
