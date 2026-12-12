package com.cimi.teams.mailbox.infrastructure;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import java.time.LocalDateTime;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Update;

/** Activation 与待办批次关联表（{@code mb_activation_item}）持久化 Mapper。 */
@Mapper
public interface ActivationItemMapper extends BaseMapper<ActivationItemEntity> {

  /**
   * 回填单条待办的确认状态与时间。
   *
   * @param activationId Activation ID
   * @param mailboxItemId 待办 ID
   * @param ackStatus 确认状态
   * @param ackedAt 确认时间
   * @return 受影响行数
   */
  @Update(
      "UPDATE mb_activation_item"
          + " SET ack_status = #{ackStatus}, acked_at = #{ackedAt}, update_time = #{ackedAt}"
          + " WHERE activation_id = #{activationId}"
          + "   AND mailbox_item_id = #{mailboxItemId}"
          + "   AND is_delete = 0")
  int markAcked(
      @Param("activationId") String activationId,
      @Param("mailboxItemId") String mailboxItemId,
      @Param("ackStatus") String ackStatus,
      @Param("ackedAt") LocalDateTime ackedAt);
}
