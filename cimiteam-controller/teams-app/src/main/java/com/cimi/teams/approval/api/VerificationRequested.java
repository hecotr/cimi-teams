package com.cimi.teams.approval.api;

/** 新建独立验证时同步发布，重复提交不重复派发。 */
public record VerificationRequested(String verificationId, String taskId, String teamId) {}
