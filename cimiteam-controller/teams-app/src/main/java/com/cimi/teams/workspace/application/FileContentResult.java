package com.cimi.teams.workspace.application;

/**
 * Workspace 文件下载或文本预览结果。
 *
 * @param fileId 文件 ID
 * @param fileName 文件名
 * @param mimeType MIME 类型
 * @param sizeBytes 文件大小（字节）
 * @param content 文件字节内容
 */
public record FileContentResult(
    String fileId, String fileName, String mimeType, long sizeBytes, byte[] content) {}
