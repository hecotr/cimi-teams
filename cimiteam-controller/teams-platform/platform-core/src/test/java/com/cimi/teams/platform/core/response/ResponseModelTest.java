package com.cimi.teams.platform.core.response;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.cimi.teams.platform.core.context.ActorType;
import com.cimi.teams.platform.core.context.EntrySource;
import com.cimi.teams.platform.core.context.RequestContext;
import com.cimi.teams.platform.core.context.RequestContextHolder;
import com.cimi.teams.platform.core.error.BizException;
import com.cimi.teams.platform.core.error.TeamsErrorCode;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/** {@link ApiResponse}、{@link PageResponse} 与 {@link CursorPageResponse} 单元测试。 */
class ResponseModelTest {

  private static final ZoneOffset BEIJING_OFFSET = ZoneOffset.ofHours(8);

  @AfterEach
  void tearDown() {
    RequestContextHolder.clear();
  }

  @Test
  void apiResponseOkShouldUseStandardCodeAndContextTraceId() {
    RequestContext ctx =
        RequestContext.builder()
            .traceId("trace-001")
            .userId("user-001")
            .actorId("user-001")
            .actorType(ActorType.HUMAN)
            .entrySource(EntrySource.WEB)
            .build();

    ApiResponse<String> response = RequestContextHolder.callWith(ctx, () -> ApiResponse.ok("data"));

    assertThat(response.code()).isEqualTo("OK");
    assertThat(response.message()).isEqualTo("success");
    assertThat(response.data()).isEqualTo("data");
    assertThat(response.traceId()).isEqualTo("trace-001");
    assertThat(response.details()).isNull();
    assertThat(response.timestamp().getOffset()).isEqualTo(BEIJING_OFFSET);
    assertThat(response.isSuccess()).isTrue();
  }

  @Test
  void apiResponseOkEmptyAndErrorShouldPopulateFields() {
    ApiResponse<Void> ok = ApiResponse.ok();
    assertThat(ok.isSuccess()).isTrue();
    assertThat(ok.data()).isNull();

    ApiResponse<Void> err = ApiResponse.error("TASK_4091", "任务已被认领", "trace-002");
    assertThat(err.isSuccess()).isFalse();
    assertThat(err.code()).isEqualTo("TASK_4091");
    assertThat(err.message()).isEqualTo("任务已被认领");
    assertThat(err.traceId()).isEqualTo("trace-002");
    assertThat(err.data()).isNull();

    BizException ex =
        new BizException(TeamsErrorCode.TASK_4091, "任务已被其他成员认领", Map.of("currentVersion", 3));
    ApiResponse<Void> errWithDetails = ApiResponse.error(ex, "trace-003");
    assertThat(errWithDetails.code()).isEqualTo("TASK_4091");
    assertThat(errWithDetails.details()).containsEntry("currentVersion", 3);
  }

  @Test
  void pageResponseShouldBeImmutableAndCalculateTotalPages() {
    List<String> mutable = new ArrayList<>(List.of("a", "b"));
    PageResponse<String> page = PageResponse.of(mutable, 45L, 1, 20);
    mutable.add("c");

    assertThat(page.items()).containsExactly("a", "b");
    assertThat(page.total()).isEqualTo(45L);
    assertThat(page.page()).isEqualTo(1);
    assertThat(page.size()).isEqualTo(20);
    assertThat(page.totalPages()).isEqualTo(3L);
    assertThatThrownBy(() -> page.items().add("x"))
        .isInstanceOf(UnsupportedOperationException.class);

    assertThat(PageResponse.empty(1, 20).totalPages()).isZero();
    assertThatThrownBy(() -> PageResponse.of(List.of(), -1L, 1, 20))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> PageResponse.of(List.of(), 0L, 0, 20))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> PageResponse.of(List.of(), 0L, 1, 0))
        .isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void cursorPageResponseShouldBeImmutable() {
    List<String> mutable = new ArrayList<>(List.of("m1", "m2"));
    CursorPageResponse<String> cursorPage = CursorPageResponse.of(mutable, "cursor-next", true);
    mutable.add("m3");

    assertThat(cursorPage.items()).containsExactly("m1", "m2");
    assertThat(cursorPage.nextCursor()).isEqualTo("cursor-next");
    assertThat(cursorPage.hasMore()).isTrue();
    assertThatThrownBy(() -> cursorPage.items().add("x"))
        .isInstanceOf(UnsupportedOperationException.class);

    CursorPageResponse<String> empty = CursorPageResponse.empty();
    assertThat(empty.items()).isEmpty();
    assertThat(empty.nextCursor()).isNull();
    assertThat(empty.hasMore()).isFalse();
  }
}
