# 个人连接器委托

V22 存储委托人的意愿。连接器执行端仍须核验委托人对源资源的权限。禁止把委托 ID 当成连接器访问令牌。

- POST `/api/v1/me/delegations` 提交 taskId、memberId、connector、operation、expiresAt（UTC 时间），返回委托 ID。委托人与目标 Agent 均需为任务所属团队的活跃成员。
- GET 同路径列出当前用户尚未到期且未撤销的委托。
- DELETE `/api/v1/me/delegations/{id}` 仅委托人可操作，可重复执行。撤销、审计、关闭该根任务下目标成员会话、清除 MCP 凭证及取消 READY 消息在同一事务中完成。其他成员的会话保持可用。
- 到期按数据库时钟判断。到期提醒、连接器网关、WebSocket KICK 和运行中 Worker 的中断尚未接入。
