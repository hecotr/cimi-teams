package com.cimi.teams.workspace.api;

/**
 * 短期文件下载地址响应 DTO（{@code phase1-api.md §10.1 & §10.3}）。
 *
 * @param fileId 文件或产物版本 ID
 * @param fileName 文件名
 * @param downloadUrl 预签名短期下载地址
 * @param expiresIn 有效期（秒）
 */
public record FileDownloadUrlDto(
    String fileId, String fileName, String downloadUrl, int expiresIn) {}
