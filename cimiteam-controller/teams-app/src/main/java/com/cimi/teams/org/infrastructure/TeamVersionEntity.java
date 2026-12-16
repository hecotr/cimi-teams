package com.cimi.teams.org.infrastructure;

import com.baomidou.mybatisplus.annotation.TableName;
import com.cimi.teams.platform.data.entity.BaseEntity;
import java.time.LocalDateTime;

/**
 * 团队配置版本实体，映射数据库表 {@code org_team_version}。
 *
 * <p>遵循 R30 规范：无 {@code status} 列，以 {@code confirmed_at} 非空表示版本已确认且不可变。
 */
@TableName("org_team_version")
public class TeamVersionEntity extends BaseEntity {

  private String teamId;
  private Integer versionNo;
  private String snapshot;
  private String remark;
  private String confirmedBy;
  private LocalDateTime confirmedAt;

  public String getTeamId() {
    return teamId;
  }

  public void setTeamId(String teamId) {
    this.teamId = teamId;
  }

  public Integer getVersionNo() {
    return versionNo;
  }

  public void setVersionNo(Integer versionNo) {
    this.versionNo = versionNo;
  }

  public String getSnapshot() {
    return snapshot;
  }

  public void setSnapshot(String snapshot) {
    this.snapshot = snapshot;
  }

  public String getRemark() {
    return remark;
  }

  public void setRemark(String remark) {
    this.remark = remark;
  }

  public String getConfirmedBy() {
    return confirmedBy;
  }

  public void setConfirmedBy(String confirmedBy) {
    this.confirmedBy = confirmedBy;
  }

  public LocalDateTime getConfirmedAt() {
    return confirmedAt;
  }

  public void setConfirmedAt(LocalDateTime confirmedAt) {
    this.confirmedAt = confirmedAt;
  }
}
