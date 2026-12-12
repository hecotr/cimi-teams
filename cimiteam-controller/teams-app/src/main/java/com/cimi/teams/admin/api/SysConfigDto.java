package com.cimi.teams.admin.api;

import java.time.LocalDateTime;

/**
 * 系统配置项 DTO（对外公开契约，AD-007 / AD-011）。
 *
 * @param id 配置记录主键 ID（32 位无横线 UUID）
 * @param key 配置键（全局唯一，如 {@code mailbox.wake_scan.interval_ms}）
 * @param value 配置值（JSON 文本，如 {@code "1000"} 或 JSON 对象字符串）
 * @param description 配置项中文说明
 * @param version 乐观锁版本号
 * @param createTime 创建时间（北京时间）
 * @param updateTime 最后更新时间（北京时间）
 */
public record SysConfigDto(
    String id,
    String key,
    String value,
    String description,
    Integer version,
    LocalDateTime createTime,
    LocalDateTime updateTime) {}
