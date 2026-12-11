package com.be16_2nd.SmartFridge.common.auth;

import com.be16_2nd.SmartFridge.common.exception.BusinessException;
import com.be16_2nd.SmartFridge.common.exception.ErrorCode;
import com.be16_2nd.SmartFridge.member.repository.MemberRepository;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.io.Encoders;
import io.jsonwebtoken.security.Keys;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.test.util.ReflectionTestUtils;

import javax.crypto.SecretKey;
import java.util.Date;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;

/**
 * 재발급 토큰이 만료·위조·형식 오류면 500 대신 다시 로그인하라는 401(INVALID_TOKEN)로 응답하는지 확인한다.
 */
class JwtTokenProviderRefreshTest {

    private final SecretKey rtKey = Jwts.SIG.HS256.key().build();
    private JwtTokenProvider provider;

    @BeforeEach
    void setUp() {
        provider = new JwtTokenProvider(mock(MemberRepository.class), mock(RedisTemplate.class));
        ReflectionTestUtils.setField(provider, "secretKeyAt", Encoders.BASE64.encode(Jwts.SIG.HS256.key().build().getEncoded()));
        ReflectionTestUtils.setField(provider, "secretKeyRt", Encoders.BASE64.encode(rtKey.getEncoded()));
        provider.init();
    }

    @Test
    void 만료된_재발급_토큰은_INVALID_TOKEN이다() {
        String expired = Jwts.builder()
                .subject(UUID.randomUUID().toString())
                .expiration(new Date(System.currentTimeMillis() - 60_000))
                .signWith(rtKey)
                .compact();

        assertInvalidToken(expired);
    }

    @Test
    void 다른_키로_서명한_재발급_토큰은_INVALID_TOKEN이다() {
        String forged = Jwts.builder()
                .subject(UUID.randomUUID().toString())
                .expiration(new Date(System.currentTimeMillis() + 60_000))
                .signWith(Keys.hmacShaKeyFor(Jwts.SIG.HS256.key().build().getEncoded()))
                .compact();

        assertInvalidToken(forged);
    }

    @Test
    void 형식이_잘못된_재발급_토큰은_INVALID_TOKEN이다() {
        assertInvalidToken("not-a-jwt");
    }

    private void assertInvalidToken(String refreshToken) {
        assertThatThrownBy(() -> provider.validateRt(refreshToken))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode").isEqualTo(ErrorCode.INVALID_TOKEN);
    }
}
