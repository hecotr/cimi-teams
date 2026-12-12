package com.cimi.teams.workspace.domain;

/** 产物版本状态机命令枚举（R30）。 */
public enum ArtifactVersionCommand {

  /** 验收通过。 */
  ACCEPT,

  /** 验收驳回。 */
  REJECT
}
