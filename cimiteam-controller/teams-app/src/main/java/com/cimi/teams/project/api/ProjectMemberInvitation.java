package com.cimi.teams.project.api;

/** 邀请由组织模块负责，审批只产生普通成员邀请，不能直接增加成员。 */
@FunctionalInterface
public interface ProjectMemberInvitation {
  void invite(String actor, String project, String user);
}
