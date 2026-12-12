package com.cimi.teams.mailbox.api;

import java.util.List;

/**
 * Worker {@code ReportAlive} 存活上报与故障对账结果 DTO（R20）。
 *
 * @param activationIdsToAbort 要求该 Worker 立即中止的 Activation ID 列表（含租约已过期但 Worker 仍在跑，以及已被取消的
 *     Activation）
 * @param reconciledFailedCount 本次对账中因缺失或失联而被标为 {@code FAILED(retryable=true)} 并退回 {@code READY} 的数量
 */
public record ReportAliveResultDto(List<String> activationIdsToAbort, int reconciledFailedCount) {}
