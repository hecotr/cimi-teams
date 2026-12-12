package com.cimi.teams.agent.infrastructure;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.cimi.teams.platform.data.entity.BaseEntity;

/**
 * Agent 定义版本持久化实体，映射 {@code agt_agent_definition_version} 表（{@code phase1-db-schema.md §5.3}）。
 *
 * <p>版本记录一经写入不可修改；配置变更时生成新版本并递增 {@code version_no}。
 */
@TableName("agt_agent_definition_version")
public class AgentDefinitionVersionEntity extends BaseEntity {

  private static final long serialVersionUID = 1L;

  /** 所属 Agent 定义 ID。 */
  @TableField("definition_id")
  private String definitionId;

  /** 版本号（从 1 递增）。 */
  @TableField("version_no")
  private Integer versionNo;

  /** AI 网关中的模型标识。 */
  @TableField("model")
  private String model;

  /** 角色指令。 */
  @TableField("instructions")
  private String instructions;

  /** 工具权限策略 JSON（对应 PostgreSQL {@code jsonb}，结构见附录 §18.2）。 */
  @TableField("tool_policy")
  private String toolPolicy;

  /** 额外允许挂载的 MCP 服务 JSON（对应 PostgreSQL {@code jsonb}）。 */
  @TableField("extra_mcp_servers")
  private String extraMcpServers;

  /** 限额配置 JSON（对应 PostgreSQL {@code jsonb}）。 */
  @TableField("limits")
  private String limits;

  /** Turn 结束后是否自动把最终输出写成正式消息。 */
  @TableField("auto_post_output")
  private Boolean autoPostOutput;

  /** 版本变更说明。 */
  @TableField("change_note")
  private String changeNote;

  /**
   * 获取所属 Agent 定义 ID。
   *
   * @return Agent 定义 ID
   */
  public String getDefinitionId() {
    return definitionId;
  }

  /**
   * 设置所属 Agent 定义 ID。
   *
   * @param definitionId Agent 定义 ID
   */
  public void setDefinitionId(String definitionId) {
    this.definitionId = definitionId;
  }

  /**
   * 获取版本号。
   *
   * @return 版本号
   */
  public Integer getVersionNo() {
    return versionNo;
  }

  /**
   * 设置版本号。
   *
   * @param versionNo 版本号
   */
  public void setVersionNo(Integer versionNo) {
    this.versionNo = versionNo;
  }

  /**
   * 获取模型标识。
   *
   * @return 模型标识
   */
  public String getModel() {
    return model;
  }

  /**
   * 设置模型标识。
   *
   * @param model 模型标识
   */
  public void setModel(String model) {
    this.model = model;
  }

  /**
   * 获取角色指令。
   *
   * @return 角色指令
   */
  public String getInstructions() {
    return instructions;
  }

  /**
   * 设置角色指令。
   *
   * @param instructions 角色指令
   */
  public void setInstructions(String instructions) {
    this.instructions = instructions;
  }

  /**
   * 获取工具权限策略 JSON。
   *
   * @return 工具权限策略 JSON
   */
  public String getToolPolicy() {
    return toolPolicy;
  }

  /**
   * 设置工具权限策略 JSON。
   *
   * @param toolPolicy 工具权限策略 JSON
   */
  public void setToolPolicy(String toolPolicy) {
    this.toolPolicy = toolPolicy;
  }

  /**
   * 获取额外 MCP 服务 JSON。
   *
   * @return 额外 MCP 服务 JSON
   */
  public String getExtraMcpServers() {
    return extraMcpServers;
  }

  /**
   * 设置额外 MCP 服务 JSON。
   *
   * @param extraMcpServers 额外 MCP 服务 JSON
   */
  public void setExtraMcpServers(String extraMcpServers) {
    this.extraMcpServers = extraMcpServers;
  }

  /**
   * 获取限额配置 JSON。
   *
   * @return 限额配置 JSON
   */
  public String getLimits() {
    return limits;
  }

  /**
   * 设置限额配置 JSON。
   *
   * @param limits 限额配置 JSON
   */
  public void setLimits(String limits) {
    this.limits = limits;
  }

  /**
   * 获取是否自动发布正式消息标志。
   *
   * @return 是否自动发布
   */
  public Boolean getAutoPostOutput() {
    return autoPostOutput;
  }

  /**
   * 设置是否自动发布正式消息标志。
   *
   * @param autoPostOutput 是否自动发布
   */
  public void setAutoPostOutput(Boolean autoPostOutput) {
    this.autoPostOutput = autoPostOutput;
  }

  /**
   * 获取版本变更说明。
   *
   * @return 变更说明
   */
  public String getChangeNote() {
    return changeNote;
  }

  /**
   * 设置版本变更说明。
   *
   * @param changeNote 变更说明
   */
  public void setChangeNote(String changeNote) {
    this.changeNote = changeNote;
  }
}
