package com.cimi.teams.mailbox.infrastructure;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.cimi.teams.mailbox.api.ActivationTimelineEntryDto;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

/** Activation 投影表（{@code mb_activation}）持久化 Mapper（含 R7 非终态 CAS SQL）。 */
@Mapper
public interface ActivationMapper extends BaseMapper<ActivationEntity> {
  @Select(
      """
    <script>
    select id from mb_activation where is_delete=0
       and status in ('CLAIMED','SUBMITTED','RUNNING','UNKNOWN') and team_id in
       <foreach item="id" collection="teams" open="(" separator="," close=")">#{id}</foreach>
    </script>
    """)
  List<String> inFlightIds(@Param("teams") List<String> teams);

  @Select("select * from mb_activation where id=#{id} and is_delete=0 for update")
  ActivationEntity lockForSteering(@Param("id") String id);

  @Select(
      "select id from mb_activation where member_session_id=#{session} and suspended_todo_id is not null and is_delete=0")
  String suspendedByMemberSession(@Param("session") String session);

  @Update(
      "update mb_activation set suspended_todo_id=#{todo} where id=#{id} and status='YIELDED' and yield_kind='YIELD_SUSPEND'")
  int suspend(@Param("id") String id, @Param("todo") String todo);

  @Select(
      value =
          """
    update mb_activation set suspended_todo_id=null,update_time=now()
    where id=#{id} and suspended_todo_id=#{todo} and is_delete=0 returning *
    """,
      affectData = true)
  ActivationEntity takeSuspension(@Param("id") String id, @Param("todo") String todo);

  @Select(
      "select id from mb_activation where suspended_todo_id is not null and is_delete=0 and (team_session_id=#{session} or team_member_id=#{member} or id=#{id})")
  List<String> waiting(
      @Param("session") String session, @Param("member") String member, @Param("id") String id);

  @Select(
      """
    select a.* from mb_activation a join mb_lease l on l.activation_id=a.id
    where a.id=#{id} and a.is_delete=0 and l.is_delete=0 and l.fencing_token=#{token}
    and l.holder_worker_id is not null and l.expires_at>#{now} for update of a
    """)
  ActivationEntity lockForReport(
      @Param("id") String id, @Param("token") long token, @Param("now") LocalDateTime now);

  @Insert(
      """
    insert into mb_activation_tool_call(activation_id,attempt,seq,tool_call_id,title,kind,status,create_time,update_time)
    values(#{id},#{attempt},#{seq},#{call},#{title},#{kind},#{status},#{now},#{now})
    on conflict(activation_id,attempt,seq) do nothing
    """)
  int appendTool(
      @Param("id") String id,
      @Param("attempt") int attempt,
      @Param("seq") long seq,
      @Param("call") String call,
      @Param("title") String title,
      @Param("kind") String kind,
      @Param("status") String status,
      @Param("now") LocalDateTime now);

  @Select(
      """
    select status,occurred_at as "at" from mb_activation_status_log
    where activation_id=#{id} and is_delete=0 order by ordinal
    """)
  List<ActivationTimelineEntryDto> timeline(@Param("id") String id);

  @Select(
      """
    select seq,attempt,tool_call_id as "toolCallId",title,kind,status,create_time as "at"
    from mb_activation_tool_call where activation_id=#{id} and is_delete=0 order by attempt,seq
    """)
  List<Map<String, Object>> toolEvents(@Param("id") String id);

  /**
   * R7 CompleteTurn 非终态 CAS 更新：仅当 Activation 处于 {@code CLAIMED}/{@code SUBMITTED}/{@code
   * RUNNING}/{@code UNKNOWN} 时落终态字段，返回 0 行表示已终态可直接幂等返回。
   *
   * @param activationId Activation ID
   * @param status 目标终态
   * @param stopReason 停止原因
   * @param yieldKind 让出类型
   * @param retryable 是否可重试
   * @param errorCode 错误码
   * @param errorMessage 错误详情
   * @param finalMessageId 正式输出消息 ID
   * @param inputTokens 输入 Token
   * @param outputTokens 输出 Token
   * @param activeExecMs 活跃执行时长（毫秒）
   * @param waitDurationMs 等待时长（毫秒）
   * @param endedAt 结束时间
   * @param now 当前时间
   * @return 受影响行数（1 表示首次落终态，0 表示已终态）
   */
  @Update(
      "UPDATE mb_activation"
          + " SET status = #{status},"
          + "     stop_reason = #{stopReason},"
          + "     yield_kind = #{yieldKind},"
          + "     retryable = #{retryable},"
          + "     error_code = #{errorCode},"
          + "     error_message = #{errorMessage},"
          + "     final_message_id = #{finalMessageId},"
          + "     input_tokens = #{inputTokens},"
          + "     output_tokens = #{outputTokens},"
          + "     active_exec_ms = #{activeExecMs},"
          + "     wait_duration_ms = #{waitDurationMs},"
          + "     ended_at = #{endedAt},"
          + "     update_time = #{now}"
          + " WHERE id = #{activationId}"
          + "   AND status IN ('CLAIMED', 'SUBMITTED', 'RUNNING', 'UNKNOWN')"
          + "   AND is_delete = 0")
  int completeTurnCas(
      @Param("activationId") String activationId,
      @Param("status") String status,
      @Param("stopReason") String stopReason,
      @Param("yieldKind") String yieldKind,
      @Param("retryable") Boolean retryable,
      @Param("errorCode") String errorCode,
      @Param("errorMessage") String errorMessage,
      @Param("finalMessageId") String finalMessageId,
      @Param("inputTokens") Long inputTokens,
      @Param("outputTokens") Long outputTokens,
      @Param("activeExecMs") Long activeExecMs,
      @Param("waitDurationMs") long waitDurationMs,
      @Param("endedAt") LocalDateTime endedAt,
      @Param("now") LocalDateTime now);

  /**
   * 终态回填正式输出消息 ID（配合 {@link #completeTurnCas} 使用）。
   *
   * @param activationId Activation ID
   * @param finalMessageId 正式输出消息 ID
   * @param now 当前时间
   * @return 受影响行数
   */
  @Update(
      "UPDATE mb_activation"
          + " SET final_message_id = #{finalMessageId}, update_time = #{now}"
          + " WHERE id = #{activationId} AND is_delete = 0")
  int updateFinalMessageId(
      @Param("activationId") String activationId,
      @Param("finalMessageId") String finalMessageId,
      @Param("now") LocalDateTime now);

  /**
   * Count actual running turns across nodes. A pending permission frees one slot until all requests
   * resolve.
   */
  @Select(
      """
 select count(*) from mb_activation a
 where a.team_id=#{teamId} and a.status in ('CLAIMED','SUBMITTED','RUNNING','UNKNOWN') and a.is_delete=0
 and not exists (select 1 from ap_human_todo t where t.activation_id=a.id and t.team_id=a.team_id
 and t.kind='PERMISSION_APPROVAL' and t.status='OPEN' and t.is_delete=0)
 """)
  long countExecuting(@Param("teamId") String teamId);

  /**
   * 查询指定协作会话下当前所有在途 Activation（供 R27 级联取消）。
   *
   * @param teamSessionId 协作会话 ID
   * @return 在途 Activation 列表
   */
  @Select(
      "SELECT * FROM mb_activation"
          + " WHERE team_session_id = #{teamSessionId}"
          + "   AND status IN ('CLAIMED', 'SUBMITTED', 'RUNNING', 'UNKNOWN')"
          + "   AND is_delete = 0")
  List<ActivationEntity> selectInFlightByTeamSessionId(
      @Param("teamSessionId") String teamSessionId);

  /**
   * 查询指定成员当前所有在途 Activation（供成员暂停级联取消）。
   *
   * @param teamMemberId 团队成员 ID
   * @return 在途 Activation 列表
   */
  @Select(
      "SELECT * FROM mb_activation"
          + " WHERE team_member_id = #{teamMemberId}"
          + "   AND status IN ('CLAIMED', 'SUBMITTED', 'RUNNING', 'UNKNOWN')"
          + "   AND is_delete = 0")
  List<ActivationEntity> selectInFlightByTeamMemberId(@Param("teamMemberId") String teamMemberId);

  /**
   * 查询指定 Worker 当前所有在途 Activation（供 R20 ReportAlive 对账）。
   *
   * @param workerId Worker ID
   * @return 在途 Activation 列表
   */
  @Select(
      "SELECT * FROM mb_activation"
          + " WHERE worker_id = #{workerId}"
          + "   AND status IN ('CLAIMED', 'SUBMITTED', 'RUNNING', 'UNKNOWN')"
          + "   AND is_delete = 0")
  List<ActivationEntity> selectInFlightByWorkerId(@Param("workerId") String workerId);

  /**
   * 查询指定成员会话当前在途 Activation（供 R24 MCP 鉴权）。
   *
   * @param memberSessionId 成员会话 ID
   * @return 在途 Activation，不存在返回 {@code null}
   */
  @Select(
      "SELECT * FROM mb_activation"
          + " WHERE member_session_id = #{memberSessionId}"
          + "   AND status IN ('CLAIMED', 'SUBMITTED', 'RUNNING', 'UNKNOWN')"
          + "   AND is_delete = 0"
          + " ORDER BY claimed_at DESC"
          + " LIMIT 1")
  ActivationEntity selectInFlightByMemberSessionId(
      @Param("memberSessionId") String memberSessionId);

  /**
   * 查询指定成员会话最近一条已结束的 Activation（用于判定 {@code previous_turn_interrupted}）。
   *
   * @param memberSessionId 成员会话 ID
   * @return 最近一条终态 Activation，不存在返回 {@code null}
   */
  @Select(
      "SELECT * FROM mb_activation"
          + " WHERE member_session_id = #{memberSessionId}"
          + "   AND status IN ('SUCCEEDED', 'FAILED', 'CANCELLED', 'YIELDED')"
          + "   AND is_delete = 0"
          + " ORDER BY claimed_at DESC"
          + " LIMIT 1")
  ActivationEntity selectLatestTerminalByMemberSessionId(
      @Param("memberSessionId") String memberSessionId);

  /**
   * 按团队查询 Activation 列表（按 {@code claimed_at} 倒序）。
   *
   * @param teamId 团队 ID
   * @param status 可选状态过滤
   * @param limit 最大条数
   * @return Activation 列表
   */
  @Select(
      "<script>"
          + "SELECT * FROM mb_activation"
          + " WHERE team_id = #{teamId} AND is_delete = 0"
          + "<if test='status != null and status != \"\"'> AND status = #{status}</if>"
          + " ORDER BY claimed_at DESC"
          + " LIMIT #{limit}"
          + "</script>")
  List<ActivationEntity> selectByTeamId(
      @Param("teamId") String teamId, @Param("status") String status, @Param("limit") int limit);

  @Select(
      """
 select a.* from mb_activation a join mb_lease l on l.activation_id=a.id and l.member_session_id=a.member_session_id
 where a.status in ('CLAIMED','SUBMITTED','RUNNING','UNKNOWN') and a.is_delete=0 and l.is_delete=0
 and l.expires_at < #{now} order by l.expires_at,a.id limit 100 for update of a,l skip locked
 """)
  List<ActivationEntity> lockExpired(@Param("now") LocalDateTime now);
}
