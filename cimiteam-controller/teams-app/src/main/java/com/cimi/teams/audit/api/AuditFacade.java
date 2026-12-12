package com.cimi.teams.audit.api;

import java.util.List;

/**
 * 审计日志模块对外门面（AD-009）。
 *
 * <p>供各业务模块追加记录关键管控/变更审计日志，并供平台审计管理端按多维条件检索审计轨迹。
 */
public interface AuditFacade {

  /**
   * 追加记录一条审计日志至 {@code aud_audit_log}。
   *
   * @param command 审计日志记录命令
   * @return 持久化后的审计日志 DTO
   */
  AuditLogDto record(RecordAuditCommand command);

  /**
   * 按操作人、资源、动作、团队、结果与时间区间查询审计日志列表（按创建时间倒序）。
   *
   * @param query 审计日志查询条件（可为 {@code null}，按默认条数返回最新审计记录）
   * @return 审计日志列表
   */
  List<AuditLogDto> listAuditLogs(AuditQuery query);
}
