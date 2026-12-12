package com.cimi.teams.admin.api;

/**
 * 新增或更新系统配置命令（AD-007 / AD-011）。
 *
 * @param key 配置键（非空，长度不超过 128）
 * @param value 配置值（非空 JSON 文本或标量值字符串）
 * @param description 配置说明（可选，长度不超过 256）
 * @param expectedVersion 乐观锁期望版本号（更新已有配置时可选校验）
 * @param operatorId 操作人 ID（为空时回退为 {@code system}）
 */
public record UpsertSysConfigCommand(
    String key, String value, String description, Integer expectedVersion, String operatorId) {}
