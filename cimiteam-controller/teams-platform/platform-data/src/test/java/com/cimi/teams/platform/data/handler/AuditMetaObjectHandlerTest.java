package com.cimi.teams.platform.data.handler;

import static org.assertj.core.api.Assertions.assertThat;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableLogic;
import com.cimi.teams.platform.core.context.ActorType;
import com.cimi.teams.platform.core.context.EntrySource;
import com.cimi.teams.platform.core.context.RequestContext;
import com.cimi.teams.platform.core.context.RequestContextHolder;
import com.cimi.teams.platform.data.entity.BaseEntity;
import java.lang.reflect.Field;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import org.apache.ibatis.reflection.MetaObject;
import org.apache.ibatis.reflection.SystemMetaObject;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

class AuditMetaObjectHandlerTest {

  private static final ZoneId BEIJING_ZONE = ZoneId.of("Asia/Shanghai");
  private static final Instant FIXED_INSTANT = Instant.parse("2026-12-12T02:30:00Z");
  private static final LocalDateTime EXPECTED_BEIJING_TIME =
      LocalDateTime.ofInstant(FIXED_INSTANT, BEIJING_ZONE);

  private final AuditMetaObjectHandler handler =
      new AuditMetaObjectHandler(Clock.fixed(FIXED_INSTANT, BEIJING_ZONE));

  @AfterEach
  void tearDown() {
    RequestContextHolder.clear();
  }

  @Test
  void insertFillDefaultsToSystemWhenNoRequestContextPresent() {
    SampleEntity entity = new SampleEntity();
    MetaObject metaObject = SystemMetaObject.forObject(entity);

    handler.insertFill(metaObject);

    assertThat(entity.getIsDelete()).isEqualTo(0);
    assertThat(entity.getCreateBy()).isEqualTo(RequestContext.SYSTEM_ACTOR_IDENTITY);
    assertThat(entity.getUpdateBy()).isEqualTo(RequestContext.SYSTEM_ACTOR_IDENTITY);
    assertThat(entity.getCreateTime()).isEqualTo(EXPECTED_BEIJING_TIME);
    assertThat(entity.getUpdateTime()).isEqualTo(EXPECTED_BEIJING_TIME);
  }

  @Test
  void insertFillUsesHumanUserIdFromRequestContext() {
    RequestContext context =
        RequestContext.builder()
            .traceId("trace-1")
            .userId("user-001")
            .actorId("user-001")
            .actorType(ActorType.HUMAN)
            .entrySource(EntrySource.WEB)
            .build();
    SampleEntity entity = new SampleEntity();
    MetaObject metaObject = SystemMetaObject.forObject(entity);

    RequestContextHolder.runWith(context, () -> handler.insertFill(metaObject));

    assertThat(entity.getCreateBy()).isEqualTo("user-001");
    assertThat(entity.getUpdateBy()).isEqualTo("user-001");
    assertThat(entity.getCreateTime()).isEqualTo(EXPECTED_BEIJING_TIME);
    assertThat(entity.getUpdateTime()).isEqualTo(EXPECTED_BEIJING_TIME);
  }

  @Test
  void insertFillUsesAgentActorIdFromRequestContext() {
    RequestContext context =
        RequestContext.builder()
            .traceId("trace-2")
            .actorId("agent-member-99")
            .actorType(ActorType.AGENT)
            .entrySource(EntrySource.MCP)
            .build();
    SampleEntity entity = new SampleEntity();
    MetaObject metaObject = SystemMetaObject.forObject(entity);

    RequestContextHolder.runWith(context, () -> handler.insertFill(metaObject));

    assertThat(entity.getCreateBy()).isEqualTo("agent-member-99");
    assertThat(entity.getUpdateBy()).isEqualTo("agent-member-99");
  }

  @Test
  void updateFillRefreshesUpdateAuditFieldsEvenWhenPreviouslyPopulated() {
    SampleEntity entity = new SampleEntity();
    LocalDateTime originalCreateTime = LocalDateTime.of(2026, 12, 1, 8, 0);
    entity.setCreateBy("creator-1");
    entity.setCreateTime(originalCreateTime);
    entity.setUpdateBy("creator-1");
    entity.setUpdateTime(originalCreateTime);

    RequestContext context =
        RequestContext.builder()
            .traceId("trace-3")
            .userId("editor-2")
            .actorType(ActorType.HUMAN)
            .entrySource(EntrySource.WEB)
            .build();
    MetaObject metaObject = SystemMetaObject.forObject(entity);

    RequestContextHolder.runWith(context, () -> handler.updateFill(metaObject));

    assertThat(entity.getCreateBy()).isEqualTo("creator-1");
    assertThat(entity.getCreateTime()).isEqualTo(originalCreateTime);
    assertThat(entity.getUpdateBy()).isEqualTo("editor-2");
    assertThat(entity.getUpdateTime()).isEqualTo(EXPECTED_BEIJING_TIME);
  }

  @Test
  void baseEntityDeclaresExpectedMyBatisPlusAnnotations() throws NoSuchFieldException {
    Field idField = BaseEntity.class.getDeclaredField("id");
    TableId tableId = idField.getAnnotation(TableId.class);
    assertThat(tableId).isNotNull();
    assertThat(tableId.type()).isEqualTo(IdType.ASSIGN_UUID);

    Field isDeleteField = BaseEntity.class.getDeclaredField("isDelete");
    TableLogic tableLogic = isDeleteField.getAnnotation(TableLogic.class);
    assertThat(tableLogic).isNotNull();
    assertThat(tableLogic.value()).isEqualTo("0");
    assertThat(tableLogic.delval()).isEqualTo("1");

    Field createByField = BaseEntity.class.getDeclaredField("createBy");
    assertThat(createByField.getAnnotation(TableField.class).fill()).isEqualTo(FieldFill.INSERT);

    Field updateByField = BaseEntity.class.getDeclaredField("updateBy");
    assertThat(updateByField.getAnnotation(TableField.class).fill())
        .isEqualTo(FieldFill.INSERT_UPDATE);
  }

  private static final class SampleEntity extends BaseEntity {}
}
