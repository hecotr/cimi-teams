package com.cimi.teams.platform.data.idempotency;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.cimi.teams.platform.data.entity.BaseEntity;
import java.time.LocalDateTime;

/** 接口幂等记录实体，映射数据库表 {@code idempotency_record}（{@code phase1-db-schema.md §17.3}）。 */
@TableName("idempotency_record")
public class IdempotencyRecordEntity extends BaseEntity {

  private static final long serialVersionUID = 1L;

  /** 请求头 {@code Idempotency-Key}（≤ 128 字符）。 */
  @TableField("idem_key")
  private String idemKey;

  /** 调用主体标识（用户 ID / Agent 成员 ID / 服务标识）。 */
  @TableField("principal_id")
  private String principalId;

  /** 请求体摘要（SHA-256 64 位小写十六进制）。 */
  @TableField("request_hash")
  private String requestHash;

  /** 处理状态：{@code PROCESSING} 或 {@code DONE}。 */
  @TableField("status")
  private String status;

  /** 首次执行完成的 HTTP 响应状态码。 */
  @TableField("response_code")
  private Integer responseCode;

  /** 首次执行完成的 JSON 响应体快照（对应 PostgreSQL {@code jsonb}）。 */
  @TableField("response_body")
  private String responseBody;

  /** 过期时间（北京时间，默认 24 小时后过期）。 */
  @TableField("expires_at")
  private LocalDateTime expiresAt;

  /**
   * 获取幂等键。
   *
   * @return 幂等键
   */
  public String getIdemKey() {
    return idemKey;
  }

  /**
   * 设置幂等键。
   *
   * @param idemKey 幂等键
   */
  public void setIdemKey(String idemKey) {
    this.idemKey = idemKey;
  }

  /**
   * 获取调用主体标识。
   *
   * @return 调用主体标识
   */
  public String getPrincipalId() {
    return principalId;
  }

  /**
   * 设置调用主体标识。
   *
   * @param principalId 调用主体标识
   */
  public void setPrincipalId(String principalId) {
    this.principalId = principalId;
  }

  /**
   * 获取请求摘要哈希。
   *
   * @return 请求摘要哈希
   */
  public String getRequestHash() {
    return requestHash;
  }

  /**
   * 设置请求摘要哈希。
   *
   * @param requestHash 请求摘要哈希
   */
  public void setRequestHash(String requestHash) {
    this.requestHash = requestHash;
  }

  /**
   * 获取处理状态。
   *
   * @return 状态字符串
   */
  public String getStatus() {
    return status;
  }

  /**
   * 设置处理状态。
   *
   * @param status 状态字符串
   */
  public void setStatus(String status) {
    this.status = status;
  }

  /**
   * 获取缓存的 HTTP 响应状态码。
   *
   * @return HTTP 状态码
   */
  public Integer getResponseCode() {
    return responseCode;
  }

  /**
   * 设置缓存的 HTTP 响应状态码。
   *
   * @param responseCode HTTP 状态码
   */
  public void setResponseCode(Integer responseCode) {
    this.responseCode = responseCode;
  }

  /**
   * 获取缓存的 JSON 响应体。
   *
   * @return JSON 响应体字符串
   */
  public String getResponseBody() {
    return responseBody;
  }

  /**
   * 设置缓存的 JSON 响应体。
   *
   * @param responseBody JSON 响应体字符串
   */
  public void setResponseBody(String responseBody) {
    this.responseBody = responseBody;
  }

  /**
   * 获取过期时间（北京时间）。
   *
   * @return 过期时间
   */
  public LocalDateTime getExpiresAt() {
    return expiresAt;
  }

  /**
   * 设置过期时间（北京时间）。
   *
   * @param expiresAt 过期时间
   */
  public void setExpiresAt(LocalDateTime expiresAt) {
    this.expiresAt = expiresAt;
  }
}
