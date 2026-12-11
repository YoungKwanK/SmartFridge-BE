package com.be16_2nd.SmartFridge.common.logging;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;

import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 요청 ID 가 응답 헤더와 요청 중 로그(MDC)에 같이 붙는지, 요청이 끝나면 MDC 가 비워지는지,
 * 로그인한 회원 id 가 접근 로그용으로 넘어가는지 확인한다.
 */
class RequestLoggingFilterTest {

    private final RequestLoggingFilter requestLoggingFilter = new RequestLoggingFilter();
    private final MemberMdcFilter memberMdcFilter = new MemberMdcFilter();

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
        MDC.clear();
    }

    @Test
    void 요청_ID를_응답_헤더와_요청_중_MDC에_같은_값으로_넣는다() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/fridge/1/food/list");
        MockHttpServletResponse response = new MockHttpServletResponse();
        AtomicReference<String> requestIdInChain = new AtomicReference<>();

        requestLoggingFilter.doFilter(request, response,
                (req, res) -> requestIdInChain.set(MDC.get(RequestLoggingFilter.REQUEST_ID)));

        String header = response.getHeader(RequestLoggingFilter.REQUEST_ID_HEADER);
        assertThat(header).hasSize(8);
        assertThat(requestIdInChain.get()).isEqualTo(header);
    }

    @Test
    void 요청이_끝나면_MDC를_비운다() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/member/myinfo");

        requestLoggingFilter.doFilter(request, new MockHttpServletResponse(), new MockFilterChain());

        assertThat(MDC.getCopyOfContextMap()).isNullOrEmpty();
    }

    @Test
    void actuator_요청은_요청_ID를_붙이지_않는다() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/actuator/prometheus");
        MockHttpServletResponse response = new MockHttpServletResponse();

        requestLoggingFilter.doFilter(request, response, new MockFilterChain());

        assertThat(response.getHeader(RequestLoggingFilter.REQUEST_ID_HEADER)).isNull();
    }

    @Test
    void 프로브_경로_livez_readyz는_요청_ID를_붙이지_않는다() throws Exception {
        for (String uri : List.of("/livez", "/readyz")) {
            MockHttpServletResponse response = new MockHttpServletResponse();

            requestLoggingFilter.doFilter(new MockHttpServletRequest("GET", uri), response, new MockFilterChain());

            assertThat(response.getHeader(RequestLoggingFilter.REQUEST_ID_HEADER)).as(uri).isNull();
        }
    }

    @Test
    void 로그인한_회원_id를_요청_속성과_MDC에_남긴다() throws Exception {
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(
                "f5692e15-6a55-4d77-84fa-3c1bf9071183", "", List.of(new SimpleGrantedAuthority("ROLE_USER"))));
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/member/myinfo");
        AtomicReference<String> memberIdInChain = new AtomicReference<>();

        memberMdcFilter.doFilter(request, new MockHttpServletResponse(),
                (req, res) -> memberIdInChain.set(MDC.get(RequestLoggingFilter.MEMBER_ID)));

        assertThat(request.getAttribute(RequestLoggingFilter.MEMBER_ID_ATTRIBUTE))
                .isEqualTo("f5692e15-6a55-4d77-84fa-3c1bf9071183");
        assertThat(memberIdInChain.get()).isEqualTo("f5692e15-6a55-4d77-84fa-3c1bf9071183");
    }

    @Test
    void 로그인하지_않은_요청은_회원_id를_남기지_않는다() throws Exception {
        SecurityContextHolder.getContext().setAuthentication(new AnonymousAuthenticationToken(
                "key", "anonymousUser", List.of(new SimpleGrantedAuthority("ROLE_ANONYMOUS"))));
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/enums");

        memberMdcFilter.doFilter(request, new MockHttpServletResponse(), new MockFilterChain());

        assertThat(request.getAttribute(RequestLoggingFilter.MEMBER_ID_ATTRIBUTE)).isNull();
    }
}
