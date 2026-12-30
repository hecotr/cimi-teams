package com.cimi.teams.definition.domain;

/** 协作定义状态枚举（{@code phase1-db-schema.md §6.1}）。 */
public enum CollabDefinitionStatus {

  /** 启用中，可被团队与会话引用。 */
  ACTIVE,

  /** 已停用，不可被新团队选用。 */
  DISABLED
}
