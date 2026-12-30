package com.cimi.teams.approval.infrastructure;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import java.time.LocalDateTime;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Update;

/**
 * {@code ap_human_todo} 表 MyBatis-Plus Mapper。
 *
 * <p>提供多入口唯一决定 CAS SQL、带乐观锁版本的 CAS SQL 以及 Activation 终态批量作废 SQL（R21）。
 */
@Mapper
public interface HumanTodoMapper extends BaseMapper<HumanTodoEntity> {
  @org.apache.ibatis.annotations.Select(
      """
     <script>
     select count(distinct activation_id) from ap_human_todo
      where kind='PERMISSION_APPROVAL' and status='OPEN' and is_delete=0 and activation_id in
      <foreach item="id" collection="ids" open="(" separator="," close=")">#{id}</foreach>
     </script>
     """)
  long pendingPermissions(@Param("ids") java.util.List<String> ids);

  @org.apache.ibatis.annotations.Select(
      """
    select * from ap_human_todo where activation_id=#{id} and is_delete=0 and kind='PERMISSION_APPROVAL'
    order by create_time,id for update
    """)
  java.util.List<HumanTodoEntity> lockPermissions(@Param("id") String id);

  @Update(
      """
    update ap_human_todo set assignee_user_id=#{target},read_at=null,version=version+1,
      escalate_to_user_id=case when escalate_to_user_id=#{actor} then null else escalate_to_user_id end,
      update_by=#{actor},update_time=now()
    where id=#{id} and assignee_user_id=#{actor} and version=#{version} and status='OPEN' and is_delete=0
    """)
  int transfer(
      @Param("id") String id,
      @Param("actor") String actor,
      @Param("target") String target,
      @Param("version") int version);

  @Update(
      """
    update ap_human_todo set read_at=coalesce(read_at,#{now}),update_by=#{actor},update_time=#{now}
    where id=#{id} and assignee_user_id=#{actor} and is_delete=0
    """)
  int markRead(
      @Param("id") String id, @Param("actor") String actor, @Param("now") LocalDateTime now);

  /**
   * 多入口唯一决定 CAS 更新（不强制外部传入版本号时使用）。
   *
   * @param id 待办主键 ID
   * @param decidedBy 决定人用户 ID
   * @param decidedAt 决定时间（北京时间）
   * @param decision 决定取值
   * @param decisionComment 决定意见或答复内容
   * @param decidedVia 处理入口
   * @return 成功更新的行数（1 表示抢占成功，0 表示已被并发处理或已非 {@code OPEN}）
   */
  @Update(
      "UPDATE ap_human_todo "
          + "SET status = 'DECIDED', decided_by = #{decidedBy}, decided_at = #{decidedAt}, "
          + "decision = #{decision}, decision_comment = #{decisionComment}, "
          + "decided_via = #{decidedVia}, version = version + 1, "
          + "update_by = #{decidedBy}, update_time = #{decidedAt} "
          + "WHERE id = #{id} AND status = 'OPEN' AND is_delete = 0 "
          + "AND (assignee_user_id=#{decidedBy} OR escalate_to_user_id=#{decidedBy})")
  int casDecide(
      @Param("id") String id,
      @Param("decidedBy") String decidedBy,
      @Param("decidedAt") LocalDateTime decidedAt,
      @Param("decision") String decision,
      @Param("decisionComment") String decisionComment,
      @Param("decidedVia") String decidedVia);

  /**
   * 带预期乐观锁版本号的多入口唯一决定 CAS 更新。
   *
   * @param id 待办主键 ID
   * @param decidedBy 决定人用户 ID
   * @param decidedAt 决定时间（北京时间）
   * @param decision 决定取值
   * @param decisionComment 决定意见或答复内容
   * @param decidedVia 处理入口
   * @param expectedVersion 预期版本号
   * @return 成功更新的行数（1 表示成功，0 表示并发冲突或版本不一致）
   */
  @Update(
      "UPDATE ap_human_todo "
          + "SET status = 'DECIDED', decided_by = #{decidedBy}, decided_at = #{decidedAt}, "
          + "decision = #{decision}, decision_comment = #{decisionComment}, "
          + "decided_via = #{decidedVia}, version = version + 1, "
          + "update_by = #{decidedBy}, update_time = #{decidedAt} "
          + "WHERE id = #{id} AND status = 'OPEN' AND version = #{expectedVersion} AND is_delete = 0")
  int casDecideWithVersion(
      @Param("id") String id,
      @Param("decidedBy") String decidedBy,
      @Param("decidedAt") LocalDateTime decidedAt,
      @Param("decision") String decision,
      @Param("decisionComment") String decisionComment,
      @Param("decidedVia") String decidedVia,
      @Param("expectedVersion") Integer expectedVersion);

  /**
   * Activation 进入终态时同事务批量作废其名下全部 {@code OPEN} 状态待办（R21）。
   *
   * @param activationId Activation ID
   * @param voidReason 作废原因（默认 {@code ACTIVATION_ENDED}）
   * @param operatorId 操作者 ID
   * @param now 操作时间（北京时间）
   * @return 本次作废的待办行数
   */
  @Update(
      "UPDATE ap_human_todo "
          + "SET status = 'VOIDED', void_reason = #{voidReason}, version = version + 1, "
          + "update_by = #{operatorId}, update_time = #{now} "
          + "WHERE activation_id = #{activationId} AND status = 'OPEN' AND is_delete = 0")
  int voidOpenByActivation(
      @Param("activationId") String activationId,
      @Param("voidReason") String voidReason,
      @Param("operatorId") String operatorId,
      @Param("now") LocalDateTime now);

  /**
   * 将单条 {@code OPEN} 状态待办置为 {@code VOIDED}（如版本隔离作废旧验收待办）。
   *
   * @param id 待办主键 ID
   * @param voidReason 作废原因
   * @param operatorId 操作者 ID
   * @param now 操作时间（北京时间）
   * @return 更新行数
   */
  @Update(
      "UPDATE ap_human_todo "
          + "SET status = 'VOIDED', void_reason = #{voidReason}, version = version + 1, "
          + "update_by = #{operatorId}, update_time = #{now} "
          + "WHERE id = #{id} AND status = 'OPEN' AND is_delete = 0")
  int voidOpenById(
      @Param("id") String id,
      @Param("voidReason") String voidReason,
      @Param("operatorId") String operatorId,
      @Param("now") LocalDateTime now);

  /**
   * 将单条超时 {@code OPEN} 待办原子标记为 {@code EXPIRED} 并写入 {@code escalated_at}（TD-006）。
   *
   * @param id 待办主键 ID
   * @param escalatedAt 逾期升级时间（北京时间）
   * @param operatorId 系统操作者 ID
   * @return 更新行数（1 表示抢占成功，0 表示已被处理或已升级）
   */
  @Update(
      "UPDATE ap_human_todo "
          + "SET status = 'EXPIRED', escalated_at = #{escalatedAt}, version = version + 1, "
          + "update_by = #{operatorId}, update_time = #{escalatedAt} "
          + "WHERE id = #{id} AND status = 'OPEN' AND is_delete = 0")
  int casExpireAndEscalate(
      @Param("id") String id,
      @Param("escalatedAt") LocalDateTime escalatedAt,
      @Param("operatorId") String operatorId);
}
