package com.be16_2nd.SmartFridge.common.logging;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.slf4j.MDC;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.UUID;

/**
 * 모든 API 요청에 요청 ID 를 붙이고, 요청이 끝나면 접근 로그를 한 줄 남긴다.
 * <p>
 * 요청 ID 는 MDC 에 넣으므로 이 요청을 처리하는 동안 찍히는 모든 로그에 함께 남고,
 * 응답 헤더 {@code X-Request-Id} 로도 내려가 화면 오류와 서버 로그를 이어 볼 수 있다.
 * 헤더와 본문은 남기지 않는다(JWT, 비밀번호 노출 방지).
 */
@Slf4j
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class RequestLoggingFilter extends OncePerRequestFilter {

    public static final String REQUEST_ID_HEADER = "X-Request-Id";
    static final String REQUEST_ID = "requestId";
    static final String MEMBER_ID = "memberId";
    // Security 체인이 끝나면 SecurityContext 가 비워지므로, 안쪽 필터가 회원 id 를 요청 속성에 남겨 둔다
    static final String MEMBER_ID_ATTRIBUTE = RequestLoggingFilter.class.getName() + ".memberId";

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        // 헬스 체크·메트릭 수집은 주기적으로 들어오므로 접근 로그에서 뺀다
        String uri = request.getRequestURI();
        return uri.startsWith("/actuator") || uri.equals("/livez") || uri.equals("/readyz");
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String requestId = UUID.randomUUID().toString().substring(0, 8);
        long start = System.nanoTime();
        MDC.put(REQUEST_ID, requestId);
        response.setHeader(REQUEST_ID_HEADER, requestId);
        try {
            chain.doFilter(request, response);
        } finally {
            long tookMs = (System.nanoTime() - start) / 1_000_000;
            Object memberId = request.getAttribute(MEMBER_ID_ATTRIBUTE);
            String query = request.getQueryString();
            MDC.put("httpMethod", request.getMethod());
            MDC.put("uri", request.getRequestURI());
            MDC.put("status", String.valueOf(response.getStatus()));
            MDC.put("tookMs", String.valueOf(tookMs));
            if (memberId != null) {
                MDC.put(MEMBER_ID, memberId.toString());
            }
            log.info("{} {}{} -> {} ({}ms){}", request.getMethod(), request.getRequestURI(),
                    query == null ? "" : "?" + query, response.getStatus(), tookMs,
                    memberId == null ? "" : " member=" + memberId);
            MDC.clear();
        }
    }
}
