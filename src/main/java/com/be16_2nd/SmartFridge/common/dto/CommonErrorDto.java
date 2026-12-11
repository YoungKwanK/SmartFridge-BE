package com.be16_2nd.SmartFridge.common.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@AllArgsConstructor
@NoArgsConstructor
@Data
@Builder
@JsonInclude(JsonInclude.Include.NON_NULL)
public class CommonErrorDto {
    private int status_code;
    private String status_message;
    // ErrorCode 이름 (예: MEMBER_NOT_FOUND). 서비스 규칙이 아닌 오류(입력 형식·서버 오류 등)에는 없다
    private String code;

    public CommonErrorDto(int status_code, String status_message) {
        this(status_code, status_message, null);
    }
}
