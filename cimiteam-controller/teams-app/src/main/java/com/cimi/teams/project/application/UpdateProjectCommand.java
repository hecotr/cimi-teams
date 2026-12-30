package com.cimi.teams.project.application;

/**
 * 更新项目信息命令（PRJ-002）。
 *
 * @param name 新项目名称（非空时更新）
 * @param description 新项目描述（可选）
 * @param discoverable 是否允许组织内非成员检索并申请加入（未提供时不改变）
 * @param expectedVersion 乐观锁预期版本号（可选）
 */
public record UpdateProjectCommand(
    String name, String description, Integer expectedVersion, Boolean discoverable) {
  public UpdateProjectCommand(String name, String description, Integer expectedVersion) {
    this(name, description, expectedVersion, null);
  }
}
