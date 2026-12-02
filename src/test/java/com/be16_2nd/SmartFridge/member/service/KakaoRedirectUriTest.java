package com.be16_2nd.SmartFridge.member.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 카카오 토큰 교환에 쓸 redirect_uri는 등록된 웹/앱 주소만 고르고, 그 밖의 값은 웹 주소로 처리하는지 확인한다.
 */
class KakaoRedirectUriTest {

    private static final String WEB = "http://localhost:3000/oauth/kakao/redirect";
    private static final String APP = "https://localhost/oauth/kakao/redirect";

    private final KakaoService kakaoService = new KakaoService();

    @BeforeEach
    void setUp() {
        ReflectionTestUtils.setField(kakaoService, "kakaoRedirectUri", WEB);
        ReflectionTestUtils.setField(kakaoService, "kakaoAppRedirectUri", APP);
    }

    @Test
    void 값이_없으면_웹_주소를_쓴다() {
        assertThat(kakaoService.resolveRedirectUri(null)).isEqualTo(WEB);
    }

    @Test
    void 앱_주소를_보내면_앱_주소를_쓴다() {
        assertThat(kakaoService.resolveRedirectUri(APP)).isEqualTo(APP);
    }

    @Test
    void 웹_주소를_보내면_웹_주소를_쓴다() {
        assertThat(kakaoService.resolveRedirectUri(WEB)).isEqualTo(WEB);
    }

    @Test
    void 등록되지_않은_주소는_웹_주소로_바꾼다() {
        assertThat(kakaoService.resolveRedirectUri("https://evil.example.com/callback")).isEqualTo(WEB);
    }
}
