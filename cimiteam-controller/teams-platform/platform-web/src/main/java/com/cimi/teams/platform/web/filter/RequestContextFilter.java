package com.cimi.teams.platform.web.filter;

import com.cimi.teams.platform.core.context.EntrySource;
import com.cimi.teams.platform.core.context.RequestContext;
import com.cimi.teams.platform.core.context.RequestContextHolder;
import com.cimi.teams.platform.core.id.IdGenerator;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * HTTP 请求上下文过滤器。
 *
 * <p>在每次 Web 请求进入时提取或生成 {@value #TRACE_ID_HEADER}，构造 {@link EntrySource#WEB} 的 {@link
 * RequestContext} 写入 {@link RequestContextHolder} 与响应头，并在 {@code finally} 块中严格清理上下文，防止 Tomcat
 * 线程复用导致 MDC 或用户身份串号。
 */
public class RequestContextFilter extends OncePerRequestFilter {

  /** 全链路追踪请求/响应头名称。 */
  public static final String TRACE_ID_HEADER = "X-Trace-Id";

  /** 可选项目上下文请求头名称。 */
  public static final String PROJECT_ID_HEADER = "X-Project-Id";

  /** 可选团队上下文请求头名称。 */
  public static final String TEAM_ID_HEADER = "X-Team-Id";

  private static final String FORWARDED_FOR_HEADER = "X-Forwarded-For";
  private static final int MAX_TRACE_ID_LENGTH = 64;

  @Override
  protected void doFilterInternal(
      HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
      throws ServletException, IOException {
    String traceId = resolveTraceId(request);
    RequestContext context =
        RequestContext.builder()
            .traceId(traceId)
            .projectId(trimToNull(request.getHeader(PROJECT_ID_HEADER)))
            .teamId(trimToNull(request.getHeader(TEAM_ID_HEADER)))
            .entrySource(EntrySource.WEB)
            .clientIp(resolveClientIp(request))
            .build();

    RequestContextHolder.set(context);
    response.setHeader(TRACE_ID_HEADER, traceId);
    try {
      filterChain.doFilter(request, response);
    } finally {
      RequestContextHolder.clear();
    }
  }

  private static String resolveTraceId(HttpServletRequest request) {
    String incoming = trimToNull(request.getHeader(TRACE_ID_HEADER));
    if (incoming == null || incoming.length() > MAX_TRACE_ID_LENGTH) {
      return IdGenerator.nextId();
    }
    return incoming;
  }

  private static String resolveClientIp(HttpServletRequest request) {
    String forwarded = trimToNull(request.getHeader(FORWARDED_FOR_HEADER));
    if (forwarded != null) {
      int commaIdx = forwarded.indexOf(',');
      return commaIdx > 0 ? forwarded.substring(0, commaIdx).trim() : forwarded;
    }
    return trimToNull(request.getRemoteAddr());
  }

  private static String trimToNull(String value) {
    if (value == null) {
      return null;
    }
    String trimmed = value.trim();
    return trimmed.isEmpty() ? null : trimmed;
  }
}
