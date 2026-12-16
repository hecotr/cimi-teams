package com.cimi.teams.im.domain;

/** 会话成员状态枚举（{@code im_conversation_member.status}）。 */
public enum ConversationMemberStatus {
  /** 有效成员。 */
  ACTIVE,
  /** 已移出成员（重新加入时复用原记录，R14）。 */
  REMOVED
}
