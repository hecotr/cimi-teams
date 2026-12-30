package com.cimi.teams.platform.web.exception;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.cimi.teams.platform.core.context.RequestContext;
import com.cimi.teams.platform.core.context.RequestContextHolder;
import com.cimi.teams.platform.core.error.BizException;
import com.cimi.teams.platform.core.error.CommonErrorCode;
import com.cimi.teams.platform.core.error.TeamsErrorCode;
import com.cimi.teams.platform.core.response.ApiResponse;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.ConstraintViolationException;
import jakarta.validation.Path;
import java.lang.reflect.Method;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.core.MethodParameter;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.validation.BeanPropertyBindingResult;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;

class GlobalExceptionHandlerTest {

  private static final String TRACE_ID = "0123456789abcdef0123456789abcdef";

  private final GlobalExceptionHandler handler = new GlobalExceptionHandler();

  @BeforeEach
  void setUp() {
    RequestContextHolder.set(RequestContext.builder().traceId(TRACE_ID).build());
  }

  @AfterEach
  void tearDown() {
    RequestContextHolder.clear();
  }

  @Test
  void handlesBizExceptionWithStatusCodeTraceIdAndDetails() {
    BizException ex =
        new BizException(TeamsErrorCode.TASK_4091, "任务已被其他成员认领", Map.of("currentVersion", 5));

    ResponseEntity<ApiResponse<Void>> response = handler.handleBizException(ex);

    assertThat(response.getStatusCode().value()).isEqualTo(409);
    ApiResponse<Void> body = response.getBody();
    assertThat(body).isNotNull();
    assertThat(body.code()).isEqualTo("TASK_4091");
    assertThat(body.message()).isEqualTo("任务已被其他成员认领");
    assertThat(body.traceId()).isEqualTo(TRACE_ID);
    assertThat(body.details()).containsEntry("currentVersion", 5);
  }

  @Test
  void handlesMethodArgumentNotValidExceptionWithFieldErrors() throws NoSuchMethodException {
    BeanPropertyBindingResult bindingResult = new BeanPropertyBindingResult(new Object(), "req");
    bindingResult.addError(new FieldError("req", "title", "标题不能为空"));
    Method method = SampleController.class.getDeclaredMethod("create", String.class);
    MethodArgumentNotValidException ex =
        new MethodArgumentNotValidException(new MethodParameter(method, 0), bindingResult);

    ResponseEntity<ApiResponse<Void>> response = handler.handleMethodArgumentNotValid(ex);

    assertThat(response.getStatusCode().value()).isEqualTo(400);
    ApiResponse<Void> body = response.getBody();
    assertThat(body).isNotNull();
    assertThat(body.code()).isEqualTo(CommonErrorCode.COMMON_4000.code());
    assertThat(body.traceId()).isEqualTo(TRACE_ID);
    assertThat(body.details()).containsKey("fieldErrors");
    @SuppressWarnings("unchecked")
    List<Map<String, String>> fieldErrors =
        (List<Map<String, String>>) body.details().get("fieldErrors");
    assertThat(fieldErrors).hasSize(1);
    assertThat(fieldErrors.get(0))
        .containsEntry("field", "title")
        .containsEntry("message", "标题不能为空");
  }

  @Test
  void handlesConstraintViolationExceptionWith400Common4000() {
    @SuppressWarnings("unchecked")
    ConstraintViolation<Object> violation = mock(ConstraintViolation.class);
    Path path = mock(Path.class);
    when(path.toString()).thenReturn("limit");
    when(violation.getPropertyPath()).thenReturn(path);
    when(violation.getMessage()).thenReturn("最大不能超过 100");
    ConstraintViolationException ex = new ConstraintViolationException(Set.of(violation));

    ResponseEntity<ApiResponse<Void>> response = handler.handleConstraintViolation(ex);

    assertThat(response.getStatusCode().value()).isEqualTo(400);
    assertThat(response.getBody()).isNotNull();
    assertThat(response.getBody().code()).isEqualTo(CommonErrorCode.COMMON_4000.code());
    assertThat(response.getBody().details()).containsKey("fieldErrors");
  }

  @Test
  void handlesHttpMessageNotReadableExceptionWith400Common4000() {
    HttpMessageNotReadableException ex =
        new HttpMessageNotReadableException(
            "malformed json", (org.springframework.http.HttpInputMessage) null);

    ResponseEntity<ApiResponse<Void>> response = handler.handleHttpMessageNotReadable(ex);

    assertThat(response.getStatusCode().value()).isEqualTo(400);
    assertThat(response.getBody()).isNotNull();
    assertThat(response.getBody().code()).isEqualTo(CommonErrorCode.COMMON_4000.code());
  }

  @Test
  void handlesOptimisticLockingFailureExceptionWith409Common4090() {
    ResponseEntity<ApiResponse<Void>> response =
        handler.handleOptimisticLockingFailure(
            new OptimisticLockingFailureException("version mismatch"));

    assertThat(response.getStatusCode().value()).isEqualTo(409);
    assertThat(response.getBody()).isNotNull();
    assertThat(response.getBody().code()).isEqualTo(CommonErrorCode.COMMON_4090.code());
  }

  @Test
  void handlesAccessDeniedExceptionWith403Common4030() {
    ResponseEntity<ApiResponse<Void>> response =
        handler.handleAccessDenied(new AccessDeniedException("forbidden"));

    assertThat(response.getStatusCode().value()).isEqualTo(403);
    assertThat(response.getBody()).isNotNull();
    assertThat(response.getBody().code()).isEqualTo(CommonErrorCode.COMMON_4030.code());
  }

  @Test
  void handlesUnexpectedExceptionWith500WithoutLeakingInternalMessage() {
    ResponseEntity<ApiResponse<Void>> response =
        handler.handleUnexpectedException(
            new RuntimeException("jdbc:postgresql://secret-internal"));

    assertThat(response.getStatusCode().value()).isEqualTo(500);
    ApiResponse<Void> body = response.getBody();
    assertThat(body).isNotNull();
    assertThat(body.code()).isEqualTo(CommonErrorCode.COMMON_5000.code());
    assertThat(body.message()).isEqualTo(CommonErrorCode.COMMON_5000.defaultMessage());
    assertThat(body.message()).doesNotContain("secret-internal");
    assertThat(body.traceId()).isEqualTo(TRACE_ID);
  }

  private static final class SampleController {
    @SuppressWarnings("unused")
    void create(String title) {}
  }
}
