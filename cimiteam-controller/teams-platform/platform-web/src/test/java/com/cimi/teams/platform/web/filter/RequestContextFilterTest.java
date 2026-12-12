package com.cimi.teams.platform.web.filter;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.cimi.teams.platform.core.context.EntrySource;
import com.cimi.teams.platform.core.context.RequestContext;
import com.cimi.teams.platform.core.context.RequestContextHolder;
import com.cimi.teams.platform.core.id.IdGenerator;
import jakarta.servlet.FilterChain;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

class RequestContextFilterTest {

  private final RequestContextFilter filter = new RequestContextFilter();

  @AfterEach
  void tearDown() {
    RequestContextHolder.clear();
  }

  @Test
  void propagatesIncomingTraceIdHeadersAndClearsContextAfterRequest() throws Exception {
    MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/v1/projects");
    request.addHeader(RequestContextFilter.TRACE_ID_HEADER, "incoming-trace-123");
    request.addHeader(RequestContextFilter.PROJECT_ID_HEADER, "proj-1");
    request.addHeader(RequestContextFilter.TEAM_ID_HEADER, "team-2");
    request.addHeader("X-Forwarded-For", "10.0.0.8, 10.0.0.1");
    MockHttpServletResponse response = new MockHttpServletResponse();

    AtomicReference<RequestContext> captured = new AtomicReference<>();
    FilterChain chain = (req, res) -> captured.set(RequestContextHolder.getOrNull());

    filter.doFilter(request, response, chain);

    assertThat(captured.get()).isNotNull();
    assertThat(captured.get().traceId()).isEqualTo("incoming-trace-123");
    assertThat(captured.get().entrySource()).isEqualTo(EntrySource.WEB);
    assertThat(captured.get().projectId()).isEqualTo("proj-1");
    assertThat(captured.get().teamId()).isEqualTo("team-2");
    assertThat(captured.get().clientIp()).isEqualTo("10.0.0.8");
    assertThat(response.getHeader(RequestContextFilter.TRACE_ID_HEADER))
        .isEqualTo("incoming-trace-123");
    assertThat(RequestContextHolder.getOrNull()).isNull();
  }

  @Test
  void generatesTraceIdWhenHeaderMissing() throws Exception {
    MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/v1/tasks");
    request.setRemoteAddr("127.0.0.1");
    MockHttpServletResponse response = new MockHttpServletResponse();

    AtomicReference<RequestContext> captured = new AtomicReference<>();
    filter.doFilter(
        request, response, (req, res) -> captured.set(RequestContextHolder.getOrNull()));

    assertThat(captured.get()).isNotNull();
    assertThat(IdGenerator.isValidId(captured.get().traceId())).isTrue();
    assertThat(captured.get().clientIp()).isEqualTo("127.0.0.1");
    assertThat(response.getHeader(RequestContextFilter.TRACE_ID_HEADER))
        .isEqualTo(captured.get().traceId());
    assertThat(RequestContextHolder.getOrNull()).isNull();
  }

  @Test
  void clearsRequestContextEvenWhenDownstreamThrowsException() {
    MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/v1/fail");
    MockHttpServletResponse response = new MockHttpServletResponse();

    FilterChain failingChain =
        (req, res) -> {
          assertThat(RequestContextHolder.getOrNull()).isNotNull();
          throw new IllegalStateException("downstream boom");
        };

    assertThatThrownBy(() -> filter.doFilter(request, response, failingChain))
        .isInstanceOf(IllegalStateException.class)
        .hasMessage("downstream boom");
    assertThat(RequestContextHolder.getOrNull()).isNull();
  }
}
