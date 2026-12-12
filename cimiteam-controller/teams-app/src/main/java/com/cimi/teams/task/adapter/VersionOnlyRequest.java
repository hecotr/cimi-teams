package com.cimi.teams.task.adapter;

/**
 * 仅含乐观锁版本号的请求体（用于认领、放弃认领、启动、解除阻塞、恢复、归档等操作）。
 *
 * @param expectedVersion 乐观锁期望版本（可为空）
 */
public record VersionOnlyRequest(Integer expectedVersion) {}
