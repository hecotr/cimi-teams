package com.cimi.teams.admin.adapter;

/**
 * 系统配置新增或更新 HTTP 请求体（AD-007 / AD-011）。
 *
 * @param key 配置键（必填）
 * @param value 配置值 JSON 文本（必填）
 * @param description 配置说明（可选）
 * @param expectedVersion 乐观锁期望版本号（可选）
 */
public record UpsertSysConfigRequest(
    String key, String value, String description, Integer expectedVersion) {}
