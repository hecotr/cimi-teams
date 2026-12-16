package com.cimi.teams.iam.infrastructure;

import com.baomidou.mybatisplus.annotation.TableName;
import com.cimi.teams.platform.data.entity.BaseEntity;
import java.time.LocalDateTime;

/** 刷新令牌持久化实体，映射 {@code iam_refresh_token} 表。 */
@TableName("iam_refresh_token")
public class IamRefreshTokenEntity extends BaseEntity {

  private static final long serialVersionUID = 1L;

  /** 所属用户 ID。 */
  private String userId;

  /** 刷新令牌哈希值（不存明文）。 */
  private String tokenHash;

  /** 客户端设备/浏览器信息。 */
  private String clientInfo;

  /** 过期时间（北京时间）。 */
  private LocalDateTime expiresAt;

  /** 吊销时间（北京时间，登出或停用时写入）。 */
  private LocalDateTime revokedAt;

  public String getUserId() {
    return userId;
  }

  public void setUserId(String userId) {
    this.userId = userId;
  }

  public String getTokenHash() {
    return tokenHash;
  }

  public void setTokenHash(String tokenHash) {
    this.tokenHash = tokenHash;
  }

  public String getClientInfo() {
    return clientInfo;
  }

  public void setClientInfo(String clientInfo) {
    this.clientInfo = clientInfo;
  }

  public LocalDateTime getExpiresAt() {
    return expiresAt;
  }

  public void setExpiresAt(LocalDateTime expiresAt) {
    this.expiresAt = expiresAt;
  }

  public LocalDateTime getRevokedAt() {
    return revokedAt;
  }

  public void setRevokedAt(LocalDateTime revokedAt) {
    this.revokedAt = revokedAt;
  }
}
