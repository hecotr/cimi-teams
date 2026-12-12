package com.cimi.teams.platform.core.context;

/**
 * 不可变请求上下文对象。
 *
 * <p>在 Web、WS、MCP、gRPC、MQ 与定时调度入口统一填充，记录全链路追踪标识、当前用户、执行主体、项目/团队范围与来源入口。
 *
 * @param traceId 链路追踪 ID
 * @param userId 真人用户 ID（Agent 或系统调用时可为空）
 * @param actorId 执行主体 ID（真人为 userId，Agent 为 teamMemberId，系统可为空）
 * @param actorType 执行主体类型
 * @param projectId 当前请求关联的项目 ID（可为空）
 * @param teamId 当前请求关联的团队 ID（可为空）
 * @param entrySource 入口来源
 * @param clientIp 客户端 IP（非网络入口可为空）
 */
public record RequestContext(
    String traceId,
    String userId,
    String actorId,
    ActorType actorType,
    String projectId,
    String teamId,
    EntrySource entrySource,
    String clientIp) {

  /** 系统主体落库标识常量。 */
  public static final String SYSTEM_ACTOR_IDENTITY = "system";

  /**
   * 创建上下文构建器。
   *
   * @return 新的 {@link Builder} 实例
   */
  public static Builder builder() {
    return new Builder();
  }

  /**
   * 返回用于落库公共字段 {@code create_by} / {@code update_by} 的执行主体标识。
   *
   * <ul>
   *   <li>{@link ActorType#SYSTEM}：固定返回 {@value #SYSTEM_ACTOR_IDENTITY}
   *   <li>{@link ActorType#HUMAN}：优先返回 {@code userId}，为空时回退 {@code actorId}
   *   <li>{@link ActorType#AGENT}：返回 {@code actorId}（即 Agent 团队成员 ID）
   * </ul>
   *
   * @return 非空执行主体标识
   */
  public String actorIdentity() {
    if (actorType == null || actorType == ActorType.SYSTEM) {
      return SYSTEM_ACTOR_IDENTITY;
    }
    if (actorType == ActorType.HUMAN) {
      if (isNotBlank(userId)) {
        return userId;
      }
      return isNotBlank(actorId) ? actorId : SYSTEM_ACTOR_IDENTITY;
    }
    return isNotBlank(actorId) ? actorId : SYSTEM_ACTOR_IDENTITY;
  }

  private static boolean isNotBlank(String value) {
    return value != null && !value.isBlank();
  }

  /** {@link RequestContext} 流式构建器。 */
  public static final class Builder {

    private String traceId;
    private String userId;
    private String actorId;
    private ActorType actorType;
    private String projectId;
    private String teamId;
    private EntrySource entrySource;
    private String clientIp;

    private Builder() {}

    /**
     * 设置链路追踪 ID。
     *
     * @param traceId 链路追踪 ID
     * @return 当前构建器
     */
    public Builder traceId(String traceId) {
      this.traceId = traceId;
      return this;
    }

    /**
     * 设置真人用户 ID。
     *
     * @param userId 真人用户 ID
     * @return 当前构建器
     */
    public Builder userId(String userId) {
      this.userId = userId;
      return this;
    }

    /**
     * 设置执行主体 ID。
     *
     * @param actorId 执行主体 ID
     * @return 当前构建器
     */
    public Builder actorId(String actorId) {
      this.actorId = actorId;
      return this;
    }

    /**
     * 设置执行主体类型。
     *
     * @param actorType 执行主体类型
     * @return 当前构建器
     */
    public Builder actorType(ActorType actorType) {
      this.actorType = actorType;
      return this;
    }

    /**
     * 设置项目 ID。
     *
     * @param projectId 项目 ID
     * @return 当前构建器
     */
    public Builder projectId(String projectId) {
      this.projectId = projectId;
      return this;
    }

    /**
     * 设置团队 ID。
     *
     * @param teamId 团队 ID
     * @return 当前构建器
     */
    public Builder teamId(String teamId) {
      this.teamId = teamId;
      return this;
    }

    /**
     * 设置请求入口来源。
     *
     * @param entrySource 入口来源
     * @return 当前构建器
     */
    public Builder entrySource(EntrySource entrySource) {
      this.entrySource = entrySource;
      return this;
    }

    /**
     * 设置客户端 IP。
     *
     * @param clientIp 客户端 IP
     * @return 当前构建器
     */
    public Builder clientIp(String clientIp) {
      this.clientIp = clientIp;
      return this;
    }

    /**
     * 构建不可变 {@link RequestContext} 实例。
     *
     * @return 新的 {@link RequestContext}
     */
    public RequestContext build() {
      return new RequestContext(
          traceId, userId, actorId, actorType, projectId, teamId, entrySource, clientIp);
    }
  }
}
