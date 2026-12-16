package com.cimi.teams.mailbox.infrastructure;

import com.cimi.teams.mailbox.api.ControlCommandDto;

/** Worker 控制命令本地监听器（供 {@code ControlService.WatchControls} gRPC 服务端流订阅，R17）。 */
@FunctionalInterface
public interface ControlCommandListener {

  /**
   * 收到路由至指定 Worker 的控制命令时回调。
   *
   * @param command 控制命令 DTO
   */
  void onCommand(ControlCommandDto command);
}
