# Implement：cimiteam-controller 工程骨架

环境：`JAVA_HOME=/opt/homebrew/opt/openjdk@17`，Maven 3.10.2（brew）。

## Checklist

1. [x] 写父 POM 和 `mvnw`。检查：执行 `./mvnw -q help:effective-pom` 能成功解析
2. [x] 写 teams-contracts。检查：`./mvnw -q -pl teams-contracts package` 生成 `com.cimi.teams.contracts.worker.v1` 包下的类
3. [x] 写 9 个 platform 模块的 POM 和 `package-info.java`。检查：`./mvnw -q -pl teams-platform -amd compile`
4. [x] 写 teams-app：启动类、bootstrap 角色装配、27 个业务模块包、Security 配置、配置文件、Flyway V1。检查：编译通过
5. [x] 写 teams-app 测试：Modularity、ArchUnit、角色条件。检查：`./mvnw verify -DskipITs` 全部通过
6. [x] 写 teams-it 和 docker-compose。检查：Docker 可用时执行 `./mvnw verify`，确认 IT 通过
7. [x] 执行 Spotless apply 和 check
8. [x] 写 `cimiteam-controller/README.md`，只写怎么启动、怎么测试、模块地图

## Rollback

所有产物都在 `cimiteam-controller/` 目录内，回退时删除该目录即可。
