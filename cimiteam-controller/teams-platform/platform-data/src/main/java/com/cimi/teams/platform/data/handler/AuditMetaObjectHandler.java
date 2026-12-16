package com.cimi.teams.platform.data.handler;

import com.baomidou.mybatisplus.core.handlers.MetaObjectHandler;
import com.cimi.teams.platform.core.context.RequestContext;
import com.cimi.teams.platform.core.context.RequestContextHolder;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Objects;
import org.apache.ibatis.reflection.MetaObject;

/**
 * MyBatis-Plus 公共审计字段自动填充处理器。
 *
 * <p>从 {@link RequestContextHolder} 提取当前执行主体标识（缺失时回退为 {@value
 * RequestContext#SYSTEM_ACTOR_IDENTITY}），并统一按北京时间（{@code Asia/Shanghai}）填充 {@code createTime} 与
 * {@code updateTime}。
 */
public class AuditMetaObjectHandler implements MetaObjectHandler {

  /** 北京时间时区常量。 */
  public static final ZoneId BEIJING_ZONE = ZoneId.of("Asia/Shanghai");

  /** 未删除逻辑标记默认值。 */
  private static final int NOT_DELETED = 0;

  private static final String FIELD_IS_DELETE = "isDelete";
  private static final String FIELD_CREATE_BY = "createBy";
  private static final String FIELD_CREATE_TIME = "createTime";
  private static final String FIELD_UPDATE_BY = "updateBy";
  private static final String FIELD_UPDATE_TIME = "updateTime";

  private final Clock clock;

  /** 使用北京时间系统时钟构造默认填充处理器。 */
  public AuditMetaObjectHandler() {
    this(Clock.system(BEIJING_ZONE));
  }

  /**
   * 使用自定义时钟构造填充处理器（便于单元测试固定时间）。
   *
   * @param clock 时钟实例，不能为空
   */
  public AuditMetaObjectHandler(Clock clock) {
    this.clock = Objects.requireNonNull(clock, "clock must not be null");
  }

  @Override
  public void insertFill(MetaObject metaObject) {
    String operator = resolveOperator();
    LocalDateTime now = LocalDateTime.now(clock);
    fillIfNull(metaObject, FIELD_IS_DELETE, NOT_DELETED);
    fillIfNull(metaObject, FIELD_CREATE_BY, operator);
    fillIfNull(metaObject, FIELD_CREATE_TIME, now);
    fillIfNull(metaObject, FIELD_UPDATE_BY, operator);
    fillIfNull(metaObject, FIELD_UPDATE_TIME, now);
  }

  @Override
  public void updateFill(MetaObject metaObject) {
    String operator = resolveOperator();
    LocalDateTime now = LocalDateTime.now(clock);
    if (metaObject.hasSetter(FIELD_UPDATE_BY)) {
      setFieldValByName(FIELD_UPDATE_BY, operator, metaObject);
    }
    if (metaObject.hasSetter(FIELD_UPDATE_TIME)) {
      setFieldValByName(FIELD_UPDATE_TIME, now, metaObject);
    }
  }

  private void fillIfNull(MetaObject metaObject, String fieldName, Object value) {
    if (metaObject.hasSetter(fieldName) && getFieldValByName(fieldName, metaObject) == null) {
      setFieldValByName(fieldName, value, metaObject);
    }
  }

  private static String resolveOperator() {
    RequestContext context = RequestContextHolder.getOrNull();
    return context == null ? RequestContext.SYSTEM_ACTOR_IDENTITY : context.actorIdentity();
  }
}
