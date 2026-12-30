package com.cimi.teams.platform.data.entity;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableLogic;
import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * 持久化实体抽象基类。
 *
 * <p>严格对齐 {@code phase1-db-schema.md §0.2}，统一定义 6 个表公共字段：{@code id}（32 位无横线 UUID）、{@code
 * is_delete}（逻辑删除标记，0 正常 / 1 已删除）、{@code create_by}、{@code create_time}、{@code update_by}、{@code
 * update_time}。时间统一采用北京时间（{@code Asia/Shanghai}），映射 PostgreSQL {@code timestamp} 列。
 *
 * <p>{@code version} 不属于公共字段，仅在需要乐观锁并发控制的业务实体中单独声明并标注 {@code @Version}。
 */
public abstract class BaseEntity implements Serializable {

  private static final long serialVersionUID = 1L;

  /** 主键 ID（32 位小写无横线 UUID）。 */
  @TableId(value = "id", type = IdType.ASSIGN_UUID)
  private String id;

  /** 逻辑删除标记（0 正常，1 已删除）。 */
  @TableLogic(value = "0", delval = "1")
  @TableField(value = "is_delete", fill = FieldFill.INSERT)
  private Integer isDelete;

  /** 创建人 ID（真人 userId / Agent 团队成员 ID / system）。 */
  @TableField(value = "create_by", fill = FieldFill.INSERT)
  private String createBy;

  /** 创建时间（北京时间）。 */
  @TableField(value = "create_time", fill = FieldFill.INSERT)
  private LocalDateTime createTime;

  /** 最后修改人 ID（取值规则同 {@code createBy}）。 */
  @TableField(value = "update_by", fill = FieldFill.INSERT_UPDATE)
  private String updateBy;

  /** 最后修改时间（北京时间）。 */
  @TableField(value = "update_time", fill = FieldFill.INSERT_UPDATE)
  private LocalDateTime updateTime;

  /**
   * 获取主键 ID。
   *
   * @return 主键 ID
   */
  public String getId() {
    return id;
  }

  /**
   * 设置主键 ID。
   *
   * @param id 主键 ID
   */
  public void setId(String id) {
    this.id = id;
  }

  /**
   * 获取逻辑删除标记。
   *
   * @return 0 表示正常，1 表示已删除
   */
  public Integer getIsDelete() {
    return isDelete;
  }

  /**
   * 设置逻辑删除标记。
   *
   * @param isDelete 逻辑删除标记
   */
  public void setIsDelete(Integer isDelete) {
    this.isDelete = isDelete;
  }

  /**
   * 获取创建人 ID。
   *
   * @return 创建人 ID
   */
  public String getCreateBy() {
    return createBy;
  }

  /**
   * 设置创建人 ID。
   *
   * @param createBy 创建人 ID
   */
  public void setCreateBy(String createBy) {
    this.createBy = createBy;
  }

  /**
   * 获取创建时间（北京时间）。
   *
   * @return 创建时间
   */
  public LocalDateTime getCreateTime() {
    return createTime;
  }

  /**
   * 设置创建时间（北京时间）。
   *
   * @param createTime 创建时间
   */
  public void setCreateTime(LocalDateTime createTime) {
    this.createTime = createTime;
  }

  /**
   * 获取最后修改人 ID。
   *
   * @return 最后修改人 ID
   */
  public String getUpdateBy() {
    return updateBy;
  }

  /**
   * 设置最后修改人 ID。
   *
   * @param updateBy 最后修改人 ID
   */
  public void setUpdateBy(String updateBy) {
    this.updateBy = updateBy;
  }

  /**
   * 获取最后修改时间（北京时间）。
   *
   * @return 最后修改时间
   */
  public LocalDateTime getUpdateTime() {
    return updateTime;
  }

  /**
   * 设置最后修改时间（北京时间）。
   *
   * @param updateTime 最后修改时间
   */
  public void setUpdateTime(LocalDateTime updateTime) {
    this.updateTime = updateTime;
  }
}
