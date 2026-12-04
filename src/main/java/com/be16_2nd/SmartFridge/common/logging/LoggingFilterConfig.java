package com.be16_2nd.SmartFridge.common.logging;

import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class LoggingFilterConfig {

    // Spring Security 필터(-100) 다음에 실행되어야 인증 정보를 읽을 수 있다
    @Bean
    public FilterRegistrationBean<MemberMdcFilter> memberMdcFilter() {
        FilterRegistrationBean<MemberMdcFilter> registration = new FilterRegistrationBean<>(new MemberMdcFilter());
        registration.setOrder(0);
        return registration;
    }
}
