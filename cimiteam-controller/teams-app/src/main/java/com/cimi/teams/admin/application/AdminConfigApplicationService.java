package com.cimi.teams.admin.application;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.cimi.teams.admin.api.AdminConfigFacade;
import com.cimi.teams.admin.api.SysConfigDto;
import com.cimi.teams.admin.api.UpsertSysConfigCommand;
import com.cimi.teams.admin.domain.SysConfigPolicy;
import com.cimi.teams.admin.infrastructure.SysConfigEntity;
import com.cimi.teams.admin.infrastructure.SysConfigMapper;
import com.cimi.teams.platform.core.error.BizException;
import com.cimi.teams.platform.core.error.CommonErrorCode;
import com.cimi.teams.platform.core.id.IdGenerator;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 系统配置管理应用服务（实现 {@link AdminConfigFacade}，AD-007 / AD-011）。
 *
 * <p>负责系统配置项的读取、整型安全解析、幂等新增/更新（含乐观锁并发控制）与按前缀列表查询。
 */
@Service
public class AdminConfigApplicationService implements AdminConfigFacade {

  private static final ZoneId BEIJING_ZONE = ZoneId.of("Asia/Shanghai");
  private static final int INITIAL_VERSION = 0;

  private final SysConfigMapper sysConfigMapper;

  /**
   * 构造系统配置管理应用服务。
   *
   * @param sysConfigMapper 系统配置表 Mapper
   */
  public AdminConfigApplicationService(SysConfigMapper sysConfigMapper) {
    this.sysConfigMapper = Objects.requireNonNull(sysConfigMapper);
  }

  @Override
  public Optional<String> getConfigValue(String key) {
    if (key == null || key.isBlank()) {
      return Optional.empty();
    }
    SysConfigEntity entity = findEntityByKey(key.trim());
    return Optional.ofNullable(entity).map(SysConfigEntity::getValue);
  }

  @Override
  public int getIntConfig(String key, int defaultValue) {
    return getConfigValue(key)
        .map(raw -> SysConfigPolicy.parseIntOrDefault(raw, defaultValue))
        .orElse(defaultValue);
  }

  @Override
  public Optional<SysConfigDto> findConfigByKey(String key) {
    if (key == null || key.isBlank()) {
      return Optional.empty();
    }
    SysConfigEntity entity = findEntityByKey(key.trim());
    return Optional.ofNullable(entity).map(AdminConfigApplicationService::toDto);
  }

  @Override
  @Transactional(rollbackFor = Exception.class)
  public SysConfigDto upsertConfig(UpsertSysConfigCommand command) {
    if (command == null) {
      throw new BizException(CommonErrorCode.COMMON_4000, "系统配置写入请求不能为空");
    }
    String key = SysConfigPolicy.validateKey(command.key());
    String value = SysConfigPolicy.validateValue(command.value());
    String description = SysConfigPolicy.validateDescription(command.description());
    String operator = SysConfigPolicy.normalizeOperator(command.operatorId());
    LocalDateTime now = LocalDateTime.now(BEIJING_ZONE);

    SysConfigEntity existing = findEntityByKey(key);
    if (existing == null) {
      SysConfigEntity entity = new SysConfigEntity();
      entity.setId(IdGenerator.nextId());
      entity.setKey(key);
      entity.setValue(value);
      entity.setDescription(description);
      entity.setVersion(INITIAL_VERSION);
      entity.setCreateBy(operator);
      entity.setUpdateBy(operator);
      entity.setCreateTime(now);
      entity.setUpdateTime(now);
      sysConfigMapper.insert(entity);
      return toDto(entity);
    }

    if (command.expectedVersion() != null
        && !Objects.equals(command.expectedVersion(), existing.getVersion())) {
      throw new BizException(
          CommonErrorCode.COMMON_4090, "系统配置版本冲突，当前版本为 " + existing.getVersion());
    }

    existing.setValue(value);
    if (description != null) {
      existing.setDescription(description);
    }
    existing.setUpdateBy(operator);
    existing.setUpdateTime(now);

    int updated = sysConfigMapper.updateById(existing);
    if (updated == 0) {
      throw new BizException(CommonErrorCode.COMMON_4090, "系统配置并发更新冲突，请刷新后重试");
    }
    SysConfigEntity latest = sysConfigMapper.selectById(existing.getId());
    return toDto(latest != null ? latest : existing);
  }

  @Override
  public List<SysConfigDto> listConfigs() {
    return listConfigs(null);
  }

  @Override
  public List<SysConfigDto> listConfigs(String prefix) {
    LambdaQueryWrapper<SysConfigEntity> query = new LambdaQueryWrapper<>();
    if (prefix != null && !prefix.isBlank()) {
      query.likeRight(SysConfigEntity::getKey, prefix.trim());
    }
    query.orderByAsc(SysConfigEntity::getKey);
    return sysConfigMapper.selectList(query).stream()
        .map(AdminConfigApplicationService::toDto)
        .toList();
  }

  private SysConfigEntity findEntityByKey(String key) {
    LambdaQueryWrapper<SysConfigEntity> query =
        new LambdaQueryWrapper<SysConfigEntity>().eq(SysConfigEntity::getKey, key);
    return sysConfigMapper.selectOne(query);
  }

  private static SysConfigDto toDto(SysConfigEntity entity) {
    return new SysConfigDto(
        entity.getId(),
        entity.getKey(),
        entity.getValue(),
        entity.getDescription(),
        entity.getVersion(),
        entity.getCreateTime(),
        entity.getUpdateTime());
  }
}
