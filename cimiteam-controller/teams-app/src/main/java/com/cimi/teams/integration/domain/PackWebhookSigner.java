package com.cimi.teams.integration.domain;

import java.nio.charset.StandardCharsets;
import java.util.HexFormat;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/** 对 Pack Webhook 载荷做 HMAC-SHA256 签名（OP-007）。 */
public final class PackWebhookSigner {

  /** 签名请求头名，Pack 用其校验回调来源。 */
  public static final String HEADER = "X-Pack-Signature";

  private PackWebhookSigner() {}

  /**
   * 计算载荷的 HMAC-SHA256 摘要（小写十六进制）。
   *
   * @param secret 共享签名密钥（非空）
   * @param payload 原始载荷字节
   * @return 小写十六进制摘要字符串
   */
  public static String sign(String secret, byte[] payload) {
    try {
      Mac mac = Mac.getInstance("HmacSHA256");
      mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
      return HexFormat.of().formatHex(mac.doFinal(payload));
    } catch (Exception e) {
      throw new IllegalStateException("HMAC-SHA256 签名失败", e);
    }
  }

  /**
   * 生成带算法前缀的请求头值 {@code sha256=<hex>}。
   *
   * @param secret 共享签名密钥（非空）
   * @param payload 原始载荷字节
   * @return 请求头值
   */
  public static String headerValue(String secret, byte[] payload) {
    return "sha256=" + sign(secret, payload);
  }
}
