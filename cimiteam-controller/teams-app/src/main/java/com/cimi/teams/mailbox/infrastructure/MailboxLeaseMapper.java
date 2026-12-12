package com.cimi.teams.mailbox.infrastructure;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import java.time.LocalDateTime;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

/** 成员会话独占租约表（{@code mb_lease}）持久化 Mapper（落实 R18 fencing 校验与原子递增）。 */
@Mapper
public interface MailboxLeaseMapper extends BaseMapper<MailboxLeaseEntity> {

  /**
   * 按成员会话 ID 查询租约记录。
   *
   * @param memberSessionId 成员会话 ID
   * @return 租约实体，不存在返回 {@code null}
   */
  @Select(
      "SELECT * FROM mb_lease" + " WHERE member_session_id = #{memberSessionId} AND is_delete = 0")
  MailboxLeaseEntity selectByMemberSessionId(@Param("memberSessionId") String memberSessionId);

  /**
   * 按当前绑定的 Activation ID 查询租约记录。
   *
   * @param activationId Activation ID
   * @return 租约实体，不存在返回 {@code null}
   */
  @Select("SELECT * FROM mb_lease WHERE activation_id = #{activationId} AND is_delete = 0")
  MailboxLeaseEntity selectByActivationId(@Param("activationId") String activationId);

  /**
   * 原子抢占空闲或已过期租约并递增 {@code fencing_token}（R18）。
   *
   * @param memberSessionId 成员会话 ID
   * @param workerId 领取 Worker ID
   * @param activationId 新 Activation ID
   * @param expiresAt 新过期时间
   * @param now 当前时间
   * @return 受影响行数（1 表示成功，0 表示已有其他有效持有者）
   */
  @Update(
      "UPDATE mb_lease"
          + " SET fencing_token = fencing_token + 1,"
          + "     holder_worker_id = #{workerId},"
          + "     activation_id = #{activationId},"
          + "     expires_at = #{expiresAt},"
          + "     update_time = #{now}"
          + " WHERE member_session_id = #{memberSessionId}"
          + "   AND is_delete = 0"
          + "   AND (holder_worker_id IS NULL OR expires_at < #{now})")
  int acquireLeaseAtomic(
      @Param("memberSessionId") String memberSessionId,
      @Param("workerId") String workerId,
      @Param("activationId") String activationId,
      @Param("expiresAt") LocalDateTime expiresAt,
      @Param("now") LocalDateTime now);

  /**
   * 统一 R18 fencing 校验 SQL：{@code activation_id = req.activation_id AND fencing_token =
   * req.fencing_token AND holder_worker_id IS NOT NULL}。
   *
   * @param activationId Activation ID
   * @param fencingToken fencing token
   * @return 匹配行数（1 表示有效，0 表示失效）
   */
  @Select(
      "SELECT COUNT(1) FROM mb_lease"
          + " WHERE activation_id = #{activationId}"
          + "   AND fencing_token = #{fencingToken}"
          + "   AND holder_worker_id IS NOT NULL"
          + "   AND is_delete = 0")
  int countValidFencing(
      @Param("activationId") String activationId, @Param("fencingToken") long fencingToken);

  /**
   * 原子续期租约（R18：{@code RenewLease} 额外要求 {@code expires_at >= now()}）。
   *
   * @param memberSessionId 成员会话 ID
   * @param activationId Activation ID
   * @param fencingToken fencing token
   * @param newExpiresAt 新的过期时间
   * @param now 当前时间
   * @return 受影响行数（1 表示成功，0 表示 fencing 失效或已过期）
   */
  @Update(
      "UPDATE mb_lease"
          + " SET expires_at = #{newExpiresAt}, update_time = #{now}"
          + " WHERE member_session_id = #{memberSessionId}"
          + "   AND activation_id = #{activationId}"
          + "   AND fencing_token = #{fencingToken}"
          + "   AND holder_worker_id IS NOT NULL"
          + "   AND expires_at >= #{now}"
          + "   AND is_delete = 0")
  int renewLeaseAtomic(
      @Param("memberSessionId") String memberSessionId,
      @Param("activationId") String activationId,
      @Param("fencingToken") long fencingToken,
      @Param("newExpiresAt") LocalDateTime newExpiresAt,
      @Param("now") LocalDateTime now);

  /**
   * 原子释放租约并递增 {@code fencing_token}（R18：用于 {@code ReleaseLease}）。
   *
   * @param memberSessionId 成员会话 ID
   * @param activationId Activation ID
   * @param fencingToken fencing token
   * @param now 当前时间
   * @return 受影响行数
   */
  @Update(
      "UPDATE mb_lease"
          + " SET fencing_token = fencing_token + 1,"
          + "     holder_worker_id = NULL,"
          + "     activation_id = NULL,"
          + "     expires_at = NULL,"
          + "     update_time = #{now}"
          + " WHERE member_session_id = #{memberSessionId}"
          + "   AND activation_id = #{activationId}"
          + "   AND fencing_token = #{fencingToken}"
          + "   AND holder_worker_id IS NOT NULL"
          + "   AND is_delete = 0")
  int releaseLeaseAtomic(
      @Param("memberSessionId") String memberSessionId,
      @Param("activationId") String activationId,
      @Param("fencingToken") long fencingToken,
      @Param("now") LocalDateTime now);

  /**
   * 按 Activation 原子释放租约并递增 {@code fencing_token}（R18：用于 {@code AckBatch}）。
   *
   * @param activationId Activation ID
   * @param fencingToken fencing token
   * @param now 当前时间
   * @return 受影响行数
   */
  @Update(
      "UPDATE mb_lease"
          + " SET fencing_token = fencing_token + 1,"
          + "     holder_worker_id = NULL,"
          + "     activation_id = NULL,"
          + "     expires_at = NULL,"
          + "     update_time = #{now}"
          + " WHERE activation_id = #{activationId}"
          + "   AND fencing_token = #{fencingToken}"
          + "   AND holder_worker_id IS NOT NULL"
          + "   AND is_delete = 0")
  int releaseLeaseByActivationAtomic(
      @Param("activationId") String activationId,
      @Param("fencingToken") long fencingToken,
      @Param("now") LocalDateTime now);

  /**
   * 对账接管释放租约并递增 {@code fencing_token}（R18 / R20）。
   *
   * @param memberSessionId 成员会话 ID
   * @param activationId Activation ID
   * @param now 当前时间
   * @return 受影响行数
   */
  @Update(
      "UPDATE mb_lease"
          + " SET fencing_token = fencing_token + 1,"
          + "     holder_worker_id = NULL,"
          + "     activation_id = NULL,"
          + "     expires_at = NULL,"
          + "     update_time = #{now}"
          + " WHERE member_session_id = #{memberSessionId}"
          + "   AND activation_id = #{activationId}"
          + "   AND is_delete = 0")
  int forceTakeoverLeaseAtomic(
      @Param("memberSessionId") String memberSessionId,
      @Param("activationId") String activationId,
      @Param("now") LocalDateTime now);

  /**
   * 查询指定 Worker 当前持有的所有租约记录。
   *
   * @param workerId Worker ID
   * @return 租约列表
   */
  @Select("SELECT * FROM mb_lease" + " WHERE holder_worker_id = #{workerId} AND is_delete = 0")
  List<MailboxLeaseEntity> selectByHolderWorkerId(@Param("workerId") String workerId);
}
