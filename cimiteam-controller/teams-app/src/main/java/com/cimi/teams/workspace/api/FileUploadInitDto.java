package com.cimi.teams.workspace.api;

import java.util.Map;

/**
 * 预签名文件上传初始化响应 DTO（{@code phase1-api.md §10.1}）。
 *
 * @param fileId 平台文件 ID（{@code ws_file.id}）
 * @param fileServiceId 文件管理服务文件 ID
 * @param uploadUrl 预签名上传地址
 * @param uploadMethod 上传 HTTP 方法（如 {@code PUT}）
 * @param uploadHeaders 透传上传请求头
 * @param expiresIn 预签名地址有效期（秒）
 */
public record FileUploadInitDto(
    String fileId,
    String fileServiceId,
    String uploadUrl,
    String uploadMethod,
    Map<String, String> uploadHeaders,
    int expiresIn) {}
