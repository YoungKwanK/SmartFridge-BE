package com.be16_2nd.SmartFridge.member.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@NoArgsConstructor
@AllArgsConstructor
@Data
public class RedirectDto {
    private String code;
    // 인가 요청에 쓴 redirect URI (웹/앱). 비어 있으면 웹 주소로 처리
    private String redirectUri;
}
