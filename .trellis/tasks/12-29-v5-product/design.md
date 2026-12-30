# 接口与代码边界

V5 已用 React 实现评审路径。以同一源码分别构建离线和联调入口，保留原有 dist 作为对照。VITE_CIMI_LIVE=1 启用联调。主线提供 src/live/api.js 的 live 布尔值、api(path, options = {})，path 以 / 开头且不含 /api/v1，options 为 { method, body, signal }，body 是对象。它返回 ApiResponse.data，错误抛出 Error 并携带 code、status 和 traceId。开发身份只由回环地址的本地启动器签发，保留 Java JWT 校验。默认 API 端口 18080，gRPC 19090，Kafka 19092，Web 5186。

保留原型短 ID 和路由。对接时为每个对象单独保存后端标识，前端 t 为项目，t.remoteId 为 projectId，t.members、t.bots 各自的 remoteId 是 userId、agentDefinitionId。Room 及单 Bot 会话所属的个人团队由 src/live/directory.js 的 await ensureTarget(t, target) 返回 { teamId, conversationId, members }。members 是以 UI 人或 Bot ID 为键、Java teamMemberId 为值的对象，conversationId 是团队默认会话。个人团队只包含本人和该 Bot，不对其他人开放。联调登录采用当前用户 me，实际 ID 来自 /me。示例按显式本地开发配置启用，其他环境只读已授权数据。

目录负责人导出 async connectDirectory(db, me, seed) 和 async syncDirectory(t, db)，在启动及提交后由主线调用，直接把远程 ID 写回对象。seed 是允许初始化示例的布尔值。任务负责人在 src/live/tasks.js 导出 async loadTasks(t, db) 及 async syncTasks(t, db)，主线在目录就绪后按序调用，任务写回 q.remoteId 和 q.conversationId。任务与目录代码只通过 api 调用 Java，避免调用 commit 造成递归。主线将每次变更串行化，按用户和项目保存补充的偏好、草稿、显示状态并处理并发冲突。Java 的成员、消息、任务、审批和成果等领域接口承担相应事实。不能用无条件写回的浏览器整库快照覆盖协作数据。离线回退必须由用户主动选择。

Worker 只读 contracts 下的 protobuf 和唤醒契约，走 Kafka 与 Java gRPC。执行器默认本地确定性逻辑，显式配置才启用外部执行。不得访问数据库。服务错误保留原始失败，不能生成假成功。启动与回滚仅影响独立本地实例。
