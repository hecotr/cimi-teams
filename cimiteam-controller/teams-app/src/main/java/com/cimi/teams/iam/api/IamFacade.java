package com.cimi.teams.iam.api;

import java.util.Collection;
import java.util.Map;
import java.util.Optional;

/**
 * IAM 模块对外门面接口。
 *
 * <p>其他业务模块只能通过本接口及 {@code com.cimi.teams.iam.api} 包下 DTO / 领域事件与 IAM 交互，严禁直接访问 IAM 内部 Mapper 或表。
 */
public interface IamFacade {

  /**
   * 根据用户 ID 查询用户摘要信息。
   *
   * @param userId 用户 ID
   * @return 用户摘要，不存在时返回 {@link Optional#empty()}
   */
  Optional<UserSummaryDto> findUserById(String userId);

  /**
   * 批量根据用户 ID 查询用户摘要映射。
   *
   * @param userIds 用户 ID 集合
   * @return {@code userId -> UserSummaryDto} 不可变映射（不存在的 ID 不会出现在结果中）
   */
  Map<String, UserSummaryDto> findUsersByIds(Collection<String> userIds);

  /**
   * 校验并返回处于活跃状态的用户摘要。
   *
   * @param userId 用户 ID
   * @return 活跃用户摘要
   * @throws com.cimi.teams.platform.core.error.BizException 用户不存在抛出 {@code COMMON_4040}，已停用抛出
   *     {@code AUTH_4031}
   */
  UserSummaryDto requireActiveUser(String userId);

  /**
   * 原子校验并核销一次性 WebSocket 连接票据。
   *
   * @param ticket WebSocket 票据令牌
   * @return 票据对应的活跃用户 ID
   * @throws com.cimi.teams.platform.core.error.BizException 票据无效/过期/已消费抛出 {@code WS_4011}，对应用户已停用抛出
   *     {@code AUTH_4031}
   */
  String verifyAndConsumeWsTicket(String ticket);

  /**
   * 从企业 SSO / IAM 同步用户信息（首次登录自动建档；离职时联动停用并发布 {@link UserDisabledEvent}）。
   *
   * @param command SSO 用户同步命令
   * @return 同步后的用户摘要
   */
  UserSummaryDto syncUserFromSso(SsoUserSyncCommand command);
}
