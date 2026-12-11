package com.be16_2nd.SmartFridge.common.auth;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.InsufficientAuthenticationException;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 스프링 시큐리티가 직접 쓰는 401·403 응답도 다른 에러 응답과 같은 형식(code 포함)인지 확인한다.
 */
class SecurityErrorHandlerTest {

    @Test
    void 인증_실패는_401과_UNAUTHORIZED로_응답한다() throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();

        new JwtAuthenticationHandler().commence(new MockHttpServletRequest("GET", "/fridge"), response,
                new InsufficientAuthenticationException("Full authentication is required"));

        assertThat(response.getStatus()).isEqualTo(401);
        assertThat(response.getContentAsString())
                .contains("\"code\":\"UNAUTHORIZED\"")
                .contains("로그인이 필요해요.")
                .doesNotContain("token has not found");
    }

    @Test
    void 권한_없음은_403과_ACCESS_DENIED로_응답한다() throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();

        new JwtAuthorizationHandler().handle(new MockHttpServletRequest("GET", "/admin"), response,
                new AccessDeniedException("Access Denied"));

        assertThat(response.getStatus()).isEqualTo(403);
        assertThat(response.getContentAsString())
                .contains("\"code\":\"ACCESS_DENIED\"")
                .contains("접근 권한이 없어요.");
    }
}
