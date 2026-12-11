package com.be16_2nd.SmartFridge.common.auth;

import com.be16_2nd.SmartFridge.common.exception.BusinessException;
import com.be16_2nd.SmartFridge.common.exception.ErrorCode;
import com.be16_2nd.SmartFridge.member.domain.Member;
import com.be16_2nd.SmartFridge.member.repository.MemberRepository;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.io.Decoders;
import io.jsonwebtoken.security.Keys;
import jakarta.annotation.PostConstruct;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.stereotype.Component;

import javax.crypto.SecretKey;
import java.util.Date;
import java.util.UUID;

@Component
public class JwtTokenProvider {

    @Value("${jwt.expirationAt}")
    private long expiration;

    @Value("${jwt.secretKeyAt}")
    private String secretKeyAt;

    @Value("${jwt.expirationRt}")
    private int expirationRt;

    @Value("${jwt.secretKeyRt}")
    private String secretKeyRt;

    private SecretKey secret_at_key;
    private SecretKey secret_rt_key;

    private final MemberRepository memberRepository;
    private final RedisTemplate<String, String> redisTemplate;

    public JwtTokenProvider(MemberRepository memberRepository, RedisTemplate<String, String> redisTemplate) {
        this.memberRepository = memberRepository;
        this.redisTemplate = redisTemplate;
    }

    @PostConstruct
    public void init(){
        secret_at_key = Keys.hmacShaKeyFor(Decoders.BASE64.decode(secretKeyAt));
        secret_rt_key = Keys.hmacShaKeyFor(Decoders.BASE64.decode(secretKeyRt));

    }

    // subject 는 회원 id(UUID). 이메일은 개인정보라 토큰(누구나 디코딩 가능)에 넣지 않는다
    public String createAtToken(Member member){
        String memberId = member.getId().toString();
        String role = member.getRole().toString();
        Date now = new Date();
        String token = Jwts.builder()
                .subject(memberId)
                .claim("role", role)
                .issuedAt(now)
                .expiration(new Date(now.getTime()+expiration*60*1000))
                .signWith(secret_at_key)
                .compact();
        return token;
    }

    public String createRtToken(Member member) {
        // 유효 기간이 긴 rt 토큰 생성
        String memberId = member.getId().toString();
        String role = member.getRole().toString();
        init();

        Date now = new Date();
        String refreshToken = Jwts.builder()
                .subject(memberId)
                .claim("role", role)
                .issuedAt(now)
                .expiration(new Date(now.getTime() + expirationRt * 90 * 1000L))
                .signWith(secret_rt_key)
                .compact();


        // rt 토큰을 redis에 저장 : key-value 형식으로 set
        redisTemplate.opsForValue().set(memberId, refreshToken);
        return refreshToken;
    }

    public Member validateRt(String refreshToken) {
        // rt 그 자체를 검증: 만료·위조·형식 오류는 다시 로그인해야 하는 401로 응답한다
        Claims claims;
        try {
            claims = Jwts.parser()
                    .verifyWith(secret_rt_key)
                    .build()
                    .parseSignedClaims(refreshToken)
                    .getPayload();
        } catch (JwtException | IllegalArgumentException e) {
            throw new BusinessException(ErrorCode.INVALID_TOKEN);
        }

        UUID memberId = AuthMember.parse(claims.getSubject());
        Member member = memberRepository.findById(memberId).orElseThrow(ErrorCode.MEMBER_NOT_FOUND::exception);

        // redis의 값과 비교하는 검증
        String redisRt = redisTemplate.opsForValue().get(memberId.toString());
        if (!refreshToken.equals(redisRt)) {
            throw new BusinessException(ErrorCode.INVALID_TOKEN);
        }

        return member;
    }
}
