package com.cimi.teams.task.adapter;

/**
 * 含原因与乐观锁版本号的状态流转请求体（用于阻塞、暂停、取消、失败）。
 *
 * @param reason 操作原因
 * @param expectedVersion 乐观锁期望版本
 */
public record ReasonVersionRequest(String reason, Integer expectedVersion) {}
