package com.cimi.teams.iam.infrastructure;

import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.annotation.Version;
import com.cimi.teams.platform.data.entity.BaseEntity;
import java.time.LocalDateTime;

/**
 * 用户持久化实体，映射 {@code iam_user} 表。
 *
 * <p>继承 {@link BaseEntity} 获得 6 个公共字段，并按 {@code phase1-db-schema.md §2.1} 声明 {@code @Version}
 * 乐观锁字段。
 */
@TableName("iam_user")
public class IamUserEntity extends BaseEntity {

  private static final long serialVersionUID = 1L;

  /** SSO 中的用户唯一标识。 */
  private String ssoSubject;

  /** 登录名/工号。 */
  private String username;

  /** 姓名。 */
  private String displayName;

  /** 邮箱。 */
  private String email;

  /** 手机号。 */
  private String mobile;

  /** 头像地址。 */
  private String avatarUrl;

  /** 部门名称（一期仅存展示文本）。 */
  private String department;

  /** 账号状态（{@code ACTIVE} / {@code DISABLED}）。 */
  private String status;

  /** 停用时间（北京时间）。 */
  private LocalDateTime disabledAt;

  /** 最近登录时间（北京时间）。 */
  private LocalDateTime lastLoginAt;

  /** 最近一次从企业 IAM 同步时间（北京时间）。 */
  private LocalDateTime syncedAt;

  /** 乐观锁版本号。 */
  @Version private Integer version;

  public String getSsoSubject() {
    return ssoSubject;
  }

  public void setSsoSubject(String ssoSubject) {
    this.ssoSubject = ssoSubject;
  }

  public String getUsername() {
    return username;
  }

  public void setUsername(String username) {
    this.username = username;
  }

  public String getDisplayName() {
    return displayName;
  }

  public void setDisplayName(String displayName) {
    this.displayName = displayName;
  }

  public String getEmail() {
    return email;
  }

  public void setEmail(String email) {
    this.email = email;
  }

  public String getMobile() {
    return mobile;
  }

  public void setMobile(String mobile) {
    this.mobile = mobile;
  }

  public String getAvatarUrl() {
    return avatarUrl;
  }

  public void setAvatarUrl(String avatarUrl) {
    this.avatarUrl = avatarUrl;
  }

  public String getDepartment() {
    return department;
  }

  public void setDepartment(String department) {
    this.department = department;
  }

  public String getStatus() {
    return status;
  }

  public void setStatus(String status) {
    this.status = status;
  }

  public LocalDateTime getDisabledAt() {
    return disabledAt;
  }

  public void setDisabledAt(LocalDateTime disabledAt) {
    this.disabledAt = disabledAt;
  }

  public LocalDateTime getLastLoginAt() {
    return lastLoginAt;
  }

  public void setLastLoginAt(LocalDateTime lastLoginAt) {
    this.lastLoginAt = lastLoginAt;
  }

  public LocalDateTime getSyncedAt() {
    return syncedAt;
  }

  public void setSyncedAt(LocalDateTime syncedAt) {
    this.syncedAt = syncedAt;
  }

  public Integer getVersion() {
    return version;
  }

  public void setVersion(Integer version) {
    this.version = version;
  }
}
