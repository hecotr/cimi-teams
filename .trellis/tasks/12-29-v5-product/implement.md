# 实施和验证顺序

1. 先以 2b7f0cce0250d413179d1229bf1e5803206e99de 的 V5 dist 运行 tests/screens.mjs 和 tests/check.mjs，记录原型基线。使用 JDK 17 构建 Java，检查本地容器和端口。
2. 并行修改 worker/、src/live/directory.js 与目录表单、src/live/tasks.js 与任务组件。这些目录按职责分隔。主线维护脚本、共用 API、store、会话、其他功能和 Java 扩展。保留 prototype/Cimi-Studio.html 与 prototype/cimi-studio/。
3. 核对真实 API 读写、异步队列、租约与 IM 的一致性。逐个运行 Worker 测试、Java ./mvnw verify、前端构建、浏览器离线回归与服务端往返测试。
4. 新一轮按会话和目录、任务与交付、资源和治理三路验证。检查桌面与手机图像差异、失败及刷新，不依赖开发者的自报结果。修复后重跑。
5. 在 decisions.tsv 留下证据，交付启动方式和 PR01 至 PR52 的验证层次。停用联调入口即可回到原离线版。保留数据卷，无部署和数据清理。
