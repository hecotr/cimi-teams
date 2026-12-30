package com.cimi.teams.mailbox.infrastructure;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import java.time.LocalDateTime;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

/** Agent 待办表（{@code mb_mailbox_item}）持久化 Mapper。 */
@Mapper
public interface MailboxItemMapper extends BaseMapper<MailboxItemEntity> {

  /**
   * 按 R16 领取条件查询到期可领待办（{@code status='READY' AND available_at <= now()}，按 {@code priority,
   * create_time} 升序）。
   *
   * @param memberSessionId 成员会话 ID
   * @param now 当前时间
   * @param limit 最大条数
   * @param after 前一批最后一项，仅当整批任务均未就绪时继续扫描
   * @return 到期可领待办列表
   */
  @Select(
      """
      <script>
      select * from mb_mailbox_item
       where member_session_id=#{memberSessionId} and status='READY'
         and available_at &lt;= #{now} and is_delete=0
         and not exists (select 1 from mb_activation a where a.member_session_id=#{memberSessionId}
                         and a.suspended_todo_id is not null and a.is_delete=0)
       <if test="after != null">
         and trigger_type not in ('PERMISSION_RESUME','STEER')
         and (priority,create_time,id) &gt; (#{after.priority},#{after.createTime},#{after.id})
       </if>
       order by case when trigger_type='PERMISSION_RESUME' then 0 when trigger_type='STEER' then 1 else 2 end,
                priority,create_time,id
       limit #{limit} for update
      </script>
      """)
  List<MailboxItemEntity> selectReadyBatch(
      @Param("memberSessionId") String memberSessionId,
      @Param("now") LocalDateTime now,
      @Param("limit") int limit,
      @Param("after") MailboxItemEntity after);

  /**
   * 统计指定成员会话下仍处于 {@code READY} 状态的待办条数。
   *
   * @param memberSessionId 成员会话 ID
   * @return READY 条数
   */
  @Select(
      "SELECT COUNT(1) FROM mb_mailbox_item"
          + " WHERE member_session_id = #{memberSessionId}"
          + " AND status = 'READY'"
          + " AND is_delete = 0")
  long countReadyByMemberSession(@Param("memberSessionId") String memberSessionId);

  /**
   * 按触发引用批量取消尚未领取的 {@code READY} 待办（用于消息撤回等场景）。
   *
   * @param triggerRefType 触发引用类型
   * @param triggerRefId 触发引用 ID
   * @param note 取消原因备注
   * @param now 当前时间
   * @return 取消条数
   */
  @Update(
      "UPDATE mb_mailbox_item"
          + " SET status = 'CANCELLED', result_note = #{note}, update_time = #{now}"
          + " WHERE trigger_ref_type = #{triggerRefType}"
          + " AND trigger_ref_id = #{triggerRefId}"
          + " AND status = 'READY'"
          + " AND is_delete = 0")
  int cancelReadyByTriggerRef(
      @Param("triggerRefType") String triggerRefType,
      @Param("triggerRefId") String triggerRefId,
      @Param("note") String note,
      @Param("now") LocalDateTime now);

  /**
   * 按 R27 规则同事务取消指定协作会话内所有 {@code chain_depth > 0} 的 {@code READY} 待办。
   *
   * @param teamSessionId 协作会话 ID
   * @param note 取消原因备注
   * @param now 当前时间
   * @return 取消条数
   */
  @Update(
      "UPDATE mb_mailbox_item"
          + " SET status = 'CANCELLED', result_note = #{note}, update_time = #{now}"
          + " WHERE team_session_id = #{teamSessionId}"
          + " AND (chain_depth > 0 OR trigger_type IN ('PERMISSION_RESUME','STEER'))"
          + " AND status = 'READY'"
          + " AND is_delete = 0")
  int cancelChainReadyByTeamSession(
      @Param("teamSessionId") String teamSessionId,
      @Param("note") String note,
      @Param("now") LocalDateTime now);

  /**
   * 按 R27 规则同事务取消指定 Agent 成员所有 {@code chain_depth > 0} 的 {@code READY} 待办。
   *
   * @param teamMemberId 团队成员 ID
   * @param note 取消原因备注
   * @param now 当前时间
   * @return 取消条数
   */
  @Update(
      "UPDATE mb_mailbox_item"
          + " SET status = 'CANCELLED', result_note = #{note}, update_time = #{now}"
          + " WHERE team_member_id = #{teamMemberId}"
          + " AND (chain_depth > 0 OR trigger_type IN ('PERMISSION_RESUME','STEER'))"
          + " AND status = 'READY'"
          + " AND is_delete = 0")
  int cancelChainReadyByTeamMember(
      @Param("teamMemberId") String teamMemberId,
      @Param("note") String note,
      @Param("now") LocalDateTime now);

  /**
   * 扫描所有存在到期 {@code READY} 待办且当前无有效租约的成员会话 ID（R16 {@code mailbox-wake-scan}）。
   *
   * @param now 当前时间
   * @param limit 单次最大返回会话数
   * @return 可唤醒的成员会话 ID 列表
   */
  @Select(
      "SELECT i.member_session_id"
          + " FROM mb_mailbox_item i"
          + " LEFT JOIN mb_lease l"
          + "   ON l.member_session_id = i.member_session_id AND l.is_delete = 0"
          + " WHERE i.status = 'READY'"
          + " AND NOT EXISTS (SELECT 1 FROM mb_activation a WHERE a.member_session_id=i.member_session_id AND a.suspended_todo_id IS NOT NULL AND a.is_delete=0)"
          + "   AND i.available_at <= #{now}"
          + "   AND i.is_delete = 0"
          + "   AND (l.id IS NULL OR l.holder_worker_id IS NULL OR l.expires_at < #{now})"
          + " GROUP BY i.member_session_id ORDER BY min(i.priority),max(i.last_wake_time) NULLS FIRST,min(i.create_time),i.member_session_id LIMIT #{limit}")
  List<String> selectWakeableMemberSessionIds(
      @Param("now") LocalDateTime now, @Param("limit") int limit);

  /**
   * 查询某次 Activation 关联的所有待办条目。
   *
   * @param activationId Activation ID
   * @return 待办列表
   */
  @Select(
      "SELECT * FROM mb_mailbox_item"
          + " WHERE activation_id = #{activationId}"
          + " AND is_delete = 0"
          + " ORDER BY priority ASC, create_time ASC")
  List<MailboxItemEntity> selectByActivationId(@Param("activationId") String activationId);

  @org.apache.ibatis.annotations.Update(
      "update mb_mailbox_item set status='CANCELLED',result_note='TASK_REASSIGNED',update_time=#{now},version=version+1 where task_id=#{task} and team_member_id=#{member} and status='READY' and is_delete=0")
  int cancelReassigned(
      @Param("task") String task, @Param("member") String member, @Param("now") LocalDateTime now);

  @Update(
      "update mb_mailbox_item set last_wake_time=#{now} where member_session_id=#{session} and is_delete=0 and status='READY' and available_at<=#{now}")
  int markWake(@Param("session") String session, @Param("now") LocalDateTime now);

  @Update(
      "update mb_mailbox_item set status='CANCELLED',result_note='ROUND_CLOSED',update_time=#{now},version=version+1 where team_session_id=#{session} and trigger_type='ROUNDTABLE_TURN' and status='READY' and is_delete=0")
  int cancelRoundtableTurn(@Param("session") String session, @Param("now") LocalDateTime now);
}
