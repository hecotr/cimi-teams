package com.cimi.teams.guard.api;

/**
 * 防护准入校验结果 DTO。
 *
 * @param allowed 是否允许继续唤醒
 * @param violationType 违规类型编码（放行时为 {@code null}）
 * @param reason 拦截原因（放行时为 {@code null}）
 * @param todoId 若触发人工确认，返回生成的 {@code GUARD_CONTINUE} 待办 ID
 */
public record GuardCheckResultDto(
    boolean allowed, String violationType, String reason, String todoId) {}
