package com.be16_2nd.SmartFridge.common.logging;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.MDC;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

/**
 * Spring Security 다음에 실행되어 로그인한 회원 id 를 MDC 와 요청 속성에 넣는다.
 * 서비스·예외 로그에 회원 id 가 같이 남고, 바깥의 {@link RequestLoggingFilter} 가 접근 로그에 회원 id 를 붙인다.
 * 등록 순서는 {@link LoggingFilterConfig} 에서 정한다.
 */
public class MemberMdcFilter extends OncePerRequestFilter {

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.isAuthenticated() && !(auth instanceof AnonymousAuthenticationToken)) {
            request.setAttribute(RequestLoggingFilter.MEMBER_ID_ATTRIBUTE, auth.getName());
            MDC.put(RequestLoggingFilter.MEMBER_ID, auth.getName());
        }
        chain.doFilter(request, response);
    }
}
