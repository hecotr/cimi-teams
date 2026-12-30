package com.cimi.teams.admin.api;

import java.util.List;
import java.util.Optional;

/**
 * 系统配置管理对外门面契约（{@code admin.api}，AD-007 / AD-011）。
 *
 * <p>供 {@code mailbox}、{@code guard}、{@code im}、{@code approval}、{@code ops} 等其他业务模块在遵守 Spring
 * Modulith 边界的前提下读取与维护全局运行时系统配置。
 */
public interface AdminConfigFacade {

  /**
   * 按配置键读取原始配置值字符串。
   *
   * @param key 配置键
   * @return 原始配置值，不存在时返回 {@link Optional#empty()}
   */
  Optional<String> getConfigValue(String key);

  /**
   * 按配置键读取整型配置值；配置不存在或格式无法解析为整数时返回默认值。
   *
   * @param key 配置键
   * @param defaultValue 缺失或解析失败时的默认值
   * @return 解析后的整型配置值或默认值
   */
  int getIntConfig(String key, int defaultValue);

  /**
   * 按配置键查询完整配置项详情。
   *
   * @param key 配置键
   * @return 配置项 DTO，不存在时返回 {@link Optional#empty()}
   */
  Optional<SysConfigDto> findConfigByKey(String key);

  /**
   * 幂等新增或更新一条系统配置（支持乐观锁版本校验）。
   *
   * @param command 新增或更新命令
   * @return 持久化后的配置项 DTO
   */
  SysConfigDto upsertConfig(UpsertSysConfigCommand command);

  /**
   * 查询全部系统配置列表（按键字典序升序排列）。
   *
   * @return 系统配置列表
   */
  List<SysConfigDto> listConfigs();

  /**
   * 按可选前缀筛选系统配置列表（按键字典序升序排列）。
   *
   * @param prefix 可选配置键前缀（为空或空白时返回全部）
   * @return 匹配的系统配置列表
   */
  List<SysConfigDto> listConfigs(String prefix);
}
