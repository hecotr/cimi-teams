package com.cimi.teams.workspace.adapter;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;

/**
 * 确认文件上传完成请求体（{@code POST /api/v1/files/{id}:completeUpload}）。
 *
 * @param sizeBytes 实际上传大小（字节，可选）
 * @param sha256 实际 SHA-256 哈希（可选）
 */
public record CompleteFileUploadRequest(
    @Min(value = 0, message = "文件大小不能为负数") Long sizeBytes,
    @Size(max = 64, message = "sha256 不能超过 64 字符") String sha256) {}
