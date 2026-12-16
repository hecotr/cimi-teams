package com.cimi.teams.definition.infrastructure;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.cimi.teams.platform.data.entity.BaseEntity;

/** 协作定义不可变版本持久化实体，映射 {@code def_collab_definition_version} 表（{@code phase1-db-schema.md §6.2}）。 */
@TableName("def_collab_definition_version")
public class CollabDefinitionVersionEntity extends BaseEntity {

  private static final long serialVersionUID = 1L;

  /** 所属协作定义 ID。 */
  @TableField("definition_id")
  private String definitionId;

  /** 版本序号（从 1 递增）。 */
  @TableField("version_no")
  private Integer versionNo;

  /** 协作模式编码（如 {@code LEADER_CENTRALIZED}）。 */
  @TableField("mode")
  private String mode;

  /** 自然语言协作说明。 */
  @TableField("instructions")
  private String instructions;

  /** 响应与路由策略 JSON（对应 PostgreSQL {@code jsonb}）。 */
  @TableField("response_policy")
  private String responsePolicy;

  /** 防循环与频控 Guard 参数 JSON（对应 PostgreSQL {@code jsonb}）。 */
  @TableField("guard_policy")
  private String guardPolicy;

  /** 自治权限策略 JSON（对应 PostgreSQL {@code jsonb}）。 */
  @TableField("autonomy_policy")
  private String autonomyPolicy;

  /**
   * 获取所属协作定义 ID。
   *
   * @return 协作定义 ID
   */
  public String getDefinitionId() {
    return definitionId;
  }

  /**
   * 设置所属协作定义 ID。
   *
   * @param definitionId 协作定义 ID
   */
  public void setDefinitionId(String definitionId) {
    this.definitionId = definitionId;
  }

  /**
   * 获取版本序号。
   *
   * @return 版本序号
   */
  public Integer getVersionNo() {
    return versionNo;
  }

  /**
   * 设置版本序号。
   *
   * @param versionNo 版本序号
   */
  public void setVersionNo(Integer versionNo) {
    this.versionNo = versionNo;
  }

  /**
   * 获取协作模式编码。
   *
   * @return 协作模式编码
   */
  public String getMode() {
    return mode;
  }

  /**
   * 设置协作模式编码。
   *
   * @param mode 协作模式编码
   */
  public void setMode(String mode) {
    this.mode = mode;
  }

  /**
   * 获取自然语言协作说明。
   *
   * @return 协作说明
   */
  public String getInstructions() {
    return instructions;
  }

  /**
   * 设置自然语言协作说明。
   *
   * @param instructions 协作说明
   */
  public void setInstructions(String instructions) {
    this.instructions = instructions;
  }

  /**
   * 获取响应与路由策略 JSON 字符串。
   *
   * @return 响应策略 JSON
   */
  public String getResponsePolicy() {
    return responsePolicy;
  }

  /**
   * 设置响应与路由策略 JSON 字符串。
   *
   * @param responsePolicy 响应策略 JSON
   */
  public void setResponsePolicy(String responsePolicy) {
    this.responsePolicy = responsePolicy;
  }

  /**
   * 获取防循环 Guard 策略 JSON 字符串。
   *
   * @return Guard 策略 JSON
   */
  public String getGuardPolicy() {
    return guardPolicy;
  }

  /**
   * 设置防循环 Guard 策略 JSON 字符串。
   *
   * @param guardPolicy Guard 策略 JSON
   */
  public void setGuardPolicy(String guardPolicy) {
    this.guardPolicy = guardPolicy;
  }

  /**
   * 获取自治权限策略 JSON 字符串。
   *
   * @return 自治权限策略 JSON
   */
  public String getAutonomyPolicy() {
    return autonomyPolicy;
  }

  /**
   * 设置自治权限策略 JSON 字符串。
   *
   * @param autonomyPolicy 自治权限策略 JSON
   */
  public void setAutonomyPolicy(String autonomyPolicy) {
    this.autonomyPolicy = autonomyPolicy;
  }
}
