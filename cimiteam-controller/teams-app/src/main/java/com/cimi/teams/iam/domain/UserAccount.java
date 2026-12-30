package com.cimi.teams.iam.domain;

import com.cimi.teams.platform.core.error.BizException;
import com.cimi.teams.platform.core.error.CommonErrorCode;
import com.cimi.teams.platform.core.error.TeamsErrorCode;
import java.time.LocalDateTime;
import java.util.Objects;

/**
 * 平台用户账号领域聚合根。
 *
 * <p>纯 Java 领域模型，不依赖任何 Spring / MyBatis-Plus / Kafka 框架类型。封装 SSO 建档、企业目录同步、登录记录与停用状态转换规则。
 */
public final class UserAccount {

  private final String id;
  private final String ssoSubject;
  private final String username;
  private String displayName;
  private String email;
  private String mobile;
  private String avatarUrl;
  private String department;
  private UserStatus status;
  private LocalDateTime disabledAt;
  private LocalDateTime lastLoginAt;
  private LocalDateTime syncedAt;
  private Integer version;

  /**
   * 构造完整用户账号领域对象（供仓储重建使用）。
   *
   * @param id 用户 ID（32 位无横线 UUID）
   * @param ssoSubject SSO 唯一标识
   * @param username 登录名/工号
   * @param displayName 显示姓名
   * @param email 邮箱
   * @param mobile 手机号
   * @param avatarUrl 头像地址
   * @param department 部门名称
   * @param status 账号状态
   * @param disabledAt 停用时间
   * @param lastLoginAt 最近登录时间
   * @param syncedAt 最近同步时间
   * @param version 乐观锁版本号
   */
  public UserAccount(
      String id,
      String ssoSubject,
      String username,
      String displayName,
      String email,
      String mobile,
      String avatarUrl,
      String department,
      UserStatus status,
      LocalDateTime disabledAt,
      LocalDateTime lastLoginAt,
      LocalDateTime syncedAt,
      Integer version) {
    this.id = requireNonBlank(id, "用户 ID 不能为空");
    this.ssoSubject = requireNonBlank(ssoSubject, "SSO 主体标识不能为空");
    this.username = requireNonBlank(username, "登录名不能为空");
    this.displayName = requireNonBlank(displayName, "用户姓名不能为空");
    this.email = email;
    this.mobile = mobile;
    this.avatarUrl = avatarUrl;
    this.department = department;
    this.status = Objects.requireNonNull(status, "status must not be null");
    this.disabledAt = disabledAt;
    this.lastLoginAt = lastLoginAt;
    this.syncedAt = syncedAt;
    this.version = version == null ? 0 : version;
  }

  /**
   * 从企业 SSO 首次登录自动建档创建活跃用户。
   *
   * @param id 新分配的 32 位 UUID
   * @param ssoSubject SSO 唯一标识
   * @param username 登录名/工号
   * @param displayName 显示姓名
   * @param email 邮箱
   * @param mobile 手机号
   * @param avatarUrl 头像地址
   * @param department 部门名称
   * @param syncedAt 同步时间（北京时间）
   * @return 新建的活跃用户领域对象
   */
  public static UserAccount createFromSso(
      String id,
      String ssoSubject,
      String username,
      String displayName,
      String email,
      String mobile,
      String avatarUrl,
      String department,
      LocalDateTime syncedAt) {
    return new UserAccount(
        id,
        ssoSubject,
        username,
        displayName,
        email,
        mobile,
        avatarUrl,
        department,
        UserStatus.ACTIVE,
        null,
        null,
        syncedAt,
        0);
  }

  /**
   * 从企业 IAM 同步用户基础资料。
   *
   * @param displayName 最新姓名
   * @param email 最新邮箱
   * @param mobile 最新手机号
   * @param avatarUrl 最新头像 URL
   * @param department 最新部门名称
   * @param syncedAt 同步时间（北京时间）
   */
  public void syncProfile(
      String displayName,
      String email,
      String mobile,
      String avatarUrl,
      String department,
      LocalDateTime syncedAt) {
    this.displayName = requireNonBlank(displayName, "用户姓名不能为空");
    this.email = email;
    this.mobile = mobile;
    this.avatarUrl = avatarUrl;
    this.department = department;
    this.syncedAt = syncedAt;
  }

  /**
   * 校验账号处于活跃状态，否则抛出 {@link TeamsErrorCode#AUTH_4031}。
   *
   * @throws BizException 账号已停用时抛出
   */
  public void requireActive() {
    if (!isActive()) {
      throw new BizException(TeamsErrorCode.AUTH_4031, "用户账号已停用");
    }
  }

  /**
   * 记录登录时间（要求账号必须处于活跃状态）。
   *
   * @param loginTime 登录时间（北京时间）
   * @throws BizException 账号已停用时抛出
   */
  public void recordLogin(LocalDateTime loginTime) {
    requireActive();
    this.lastLoginAt = Objects.requireNonNull(loginTime, "loginTime must not be null");
  }

  /**
   * 停用用户账号（幂等操作）。
   *
   * @param now 停用时间（北京时间）
   * @return {@code true} 表示本次发生状态变迁（从 ACTIVE 转为 DISABLED）；{@code false} 表示此前已停用
   */
  public boolean disable(LocalDateTime now) {
    Objects.requireNonNull(now, "now must not be null");
    if (this.status == UserStatus.DISABLED) {
      return false;
    }
    this.status = UserStatus.DISABLED;
    this.disabledAt = now;
    return true;
  }

  /**
   * 判断用户是否活跃。
   *
   * @return {@code true} 表示活跃
   */
  public boolean isActive() {
    return this.status == UserStatus.ACTIVE;
  }

  public String getId() {
    return id;
  }

  public String getSsoSubject() {
    return ssoSubject;
  }

  public String getUsername() {
    return username;
  }

  public String getDisplayName() {
    return displayName;
  }

  public String getEmail() {
    return email;
  }

  public String getMobile() {
    return mobile;
  }

  public String getAvatarUrl() {
    return avatarUrl;
  }

  public String getDepartment() {
    return department;
  }

  public UserStatus getStatus() {
    return status;
  }

  public LocalDateTime getDisabledAt() {
    return disabledAt;
  }

  public LocalDateTime getLastLoginAt() {
    return lastLoginAt;
  }

  public LocalDateTime getSyncedAt() {
    return syncedAt;
  }

  public Integer getVersion() {
    return version;
  }

  private static String requireNonBlank(String value, String message) {
    if (value == null || value.isBlank()) {
      throw new BizException(CommonErrorCode.COMMON_4000, message);
    }
    return value.trim();
  }
}
