package com.cimi.teams.integration.application;

/**
 * Pack Webhook 投递客户端抽象，隔离 HTTP 细节以便单元测试替换（OP-007）。
 *
 * <p>实现方负责把带签名的载荷投递到目标地址；投递失败（网络异常或非 2xx 响应）必须抛出异常，由调用方据此重试或转死信。
 */
@FunctionalInterface
public interface PackWebhookClient {

  /**
   * 投递一条带签名载荷。
   *
   * @param url 目标地址
   * @param signature 签名请求头值（{@code sha256=<hex>}）
   * @param payload JSON 载荷原文
   */
  void deliver(String url, String signature, String payload);
}
