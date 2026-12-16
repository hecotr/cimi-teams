package com.cimi.teams.workspace.api;

import java.time.LocalDateTime;

/**
 * Workspace 目录树条目 DTO（{@code phase1-api.md §10.2}）。
 *
 * @param path 规范化相对路径
 * @param name 文件或目录名
 * @param isDir 是否为目录
 * @param sizeBytes 文件大小（字节）
 * @param modifiedAt 最近修改时间
 * @param lock 当前有效文件锁（无锁时为 {@code null}）
 * @param writable 当前操作者是否可写
 */
public record WorkspaceTreeItemDto(
    String path,
    String name,
    boolean isDir,
    long sizeBytes,
    LocalDateTime modifiedAt,
    FileLockDto lock,
    boolean writable) {}
