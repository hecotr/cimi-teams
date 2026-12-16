package com.cimi.teams.platform.core.error;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** {@link ErrorCode}、{@link CommonErrorCode}、{@link TeamsErrorCode} 与 {@link BizException} 单元测试。 */
class ErrorCodeAndBizExceptionTest {

  @Test
  void allPhase1KeyErrorCodesShouldExistWithExpectedHttpStatus() {
    assertThat(CommonErrorCode.COMMON_4000.httpStatus()).isEqualTo(400);
    assertThat(CommonErrorCode.COMMON_4010.httpStatus()).isEqualTo(401);
    assertThat(CommonErrorCode.COMMON_4030.httpStatus()).isEqualTo(403);
    assertThat(CommonErrorCode.COMMON_4040.httpStatus()).isEqualTo(404);
    assertThat(CommonErrorCode.COMMON_4090.httpStatus()).isEqualTo(409);
    assertThat(CommonErrorCode.COMMON_4091.httpStatus()).isEqualTo(409);
    assertThat(CommonErrorCode.COMMON_4092.httpStatus()).isEqualTo(409);
    assertThat(CommonErrorCode.COMMON_4221.httpStatus()).isEqualTo(422);
    assertThat(CommonErrorCode.COMMON_4290.httpStatus()).isEqualTo(429);
    assertThat(CommonErrorCode.COMMON_5000.httpStatus()).isEqualTo(500);
    assertThat(CommonErrorCode.COMMON_5030.httpStatus()).isEqualTo(503);

    assertThat(TeamsErrorCode.AUTH_4011.httpStatus()).isEqualTo(401);
    assertThat(TeamsErrorCode.PRJ_4221.httpStatus()).isEqualTo(422);
    assertThat(TeamsErrorCode.TEAM_4091.httpStatus()).isEqualTo(409);
    assertThat(TeamsErrorCode.IM_4031.httpStatus()).isEqualTo(403);
    assertThat(TeamsErrorCode.TASK_4091.httpStatus()).isEqualTo(409);
    assertThat(TeamsErrorCode.DEC_4221.httpStatus()).isEqualTo(422);
    assertThat(TeamsErrorCode.TODO_4221.httpStatus()).isEqualTo(422);
    assertThat(TeamsErrorCode.WSP_4231.httpStatus()).isEqualTo(423);
    assertThat(TeamsErrorCode.MB_4091.httpStatus()).isEqualTo(409);
    assertThat(TeamsErrorCode.MB_4092.httpStatus()).isEqualTo(409);
    assertThat(TeamsErrorCode.MB_4291.httpStatus()).isEqualTo(429);
    assertThat(TeamsErrorCode.MCP_4031.httpStatus()).isEqualTo(403);
    assertThat(TeamsErrorCode.GUARD_4291.httpStatus()).isEqualTo(429);
    assertThat(TeamsErrorCode.WS_4011.httpStatus()).isEqualTo(401);
  }

  @Test
  void errorCodesShouldBeUniqueAcrossEnumsAndNonBlank() {
    Set<String> seen = new HashSet<>();
    for (CommonErrorCode errorCode : CommonErrorCode.values()) {
      assertThat(errorCode.code()).isEqualTo(errorCode.name());
      assertThat(errorCode.defaultMessage()).isNotBlank();
      assertThat(seen.add(errorCode.code())).isTrue();
    }
    for (TeamsErrorCode errorCode : TeamsErrorCode.values()) {
      assertThat(errorCode.code()).isEqualTo(errorCode.name());
      assertThat(errorCode.defaultMessage()).isNotBlank();
      assertThat(seen.add(errorCode.code())).isTrue();
    }
  }

  @Test
  void bizExceptionShouldCarryErrorCodeMessageAndImmutableDetails() {
    Map<String, Object> source = new HashMap<>();
    source.put("currentVersion", 5);

    BizException exception = new BizException(CommonErrorCode.COMMON_4090, "版本冲突，请刷新后重试", source);
    source.put("extra", "mutated");

    assertThat(exception.getErrorCode()).isEqualTo(CommonErrorCode.COMMON_4090);
    assertThat(exception.getCode()).isEqualTo("COMMON_4090");
    assertThat(exception.getHttpStatus()).isEqualTo(409);
    assertThat(exception.getMessage()).isEqualTo("版本冲突，请刷新后重试");
    assertThat(exception.getDetails()).containsExactly(Map.entry("currentVersion", 5));
    assertThatThrownBy(() -> exception.getDetails().put("k", "v"))
        .isInstanceOf(UnsupportedOperationException.class);
  }

  @Test
  void bizExceptionShouldFallbackToDefaultMessageAndRejectNullErrorCode() {
    BizException exception = new BizException(TeamsErrorCode.MB_4291);
    assertThat(exception.getMessage()).isEqualTo(TeamsErrorCode.MB_4291.defaultMessage());
    assertThat(exception.getDetails()).isEmpty();

    assertThatThrownBy(() -> new BizException(null)).isInstanceOf(NullPointerException.class);
  }
}
