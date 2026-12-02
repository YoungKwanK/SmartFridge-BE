package com.be16_2nd.SmartFridge.member.service;

import com.be16_2nd.SmartFridge.member.dto.AccessTokenDto;
import com.be16_2nd.SmartFridge.member.dto.KakaoProfileDto;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestClient;

@Service
@Transactional
public class KakaoService {

    @Value("${oauth.kakao.client-id}")
    private String kakaoClientId;

    @Value("${oauth.kakao.redirect-uri}")
    private String kakaoRedirectUri;

    // Capacitor 앱(https://localhost)에서 로그인할 때 돌아오는 주소
    @Value("${oauth.kakao.app-redirect-uri}")
    private String kakaoAppRedirectUri;

    // 토큰 교환의 redirect_uri는 인가 요청 때와 같아야 한다.
    // 클라이언트가 보낸 값은 등록된 웹/앱 주소일 때만 쓰고, 그 밖에는 웹 주소로 처리한다
    String resolveRedirectUri(String requested){
        if (requested != null && requested.equals(kakaoAppRedirectUri)) {
            return kakaoAppRedirectUri;
        }
        return kakaoRedirectUri;
    }

    public AccessTokenDto getAccessToken(String code, String requestedRedirectUri){
        RestClient restClient = RestClient.create();

        MultiValueMap<String, String> params = new LinkedMultiValueMap<>();
        params.add("code", code);
        params.add("client_id", kakaoClientId);
        params.add("redirect_uri", resolveRedirectUri(requestedRedirectUri));
        params.add("grant_type", "authorization_code");

        ResponseEntity<AccessTokenDto> response = restClient.post()
                .uri("https://kauth.kakao.com/oauth/token")
                .header("Content-Type", "application/x-www-form-urlencoded")
                .body(params)
                .retrieve()
                .toEntity(AccessTokenDto.class);

        return response.getBody();

    }

    public KakaoProfileDto getKakaoProfile(String token){
        RestClient restClient = RestClient.create();
        ResponseEntity<KakaoProfileDto> response = restClient.post()
                .uri("https://kapi.kakao.com/v2/user/me")
                .header("Authorization", "Bearer "+ token)
                .retrieve()
                .toEntity(KakaoProfileDto.class);
        System.out.println("profile JSON " + response.getBody());
        return response.getBody();
    }
}
