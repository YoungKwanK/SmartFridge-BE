package com.be16_2nd.SmartFridge.common.ai;

import com.be16_2nd.SmartFridge.common.exception.BusinessException;
import com.be16_2nd.SmartFridge.common.exception.ErrorCode;
import org.springframework.http.HttpStatus;

/**
 * AI 호출 실패. 원인별로 클라이언트에 내려줄 상태 코드가 정해진다
 * - 503(AI_UNAVAILABLE): 요청이 몰리거나(429) AI 서버가 일시적으로 불안정할 때 → 잠시 후 재시도 가능
 * - 502(AI_BAD_RESPONSE): 응답이 잘렸거나 거절되는 등 정상 응답을 받지 못했을 때
 */
public class AiException extends BusinessException {
    public AiException(HttpStatus status, String message) {
        super(toErrorCode(status), message);
    }

    public AiException(HttpStatus status, String message, Throwable cause) {
        super(toErrorCode(status), message, cause);
    }

    private static ErrorCode toErrorCode(HttpStatus status) {
        return status == HttpStatus.SERVICE_UNAVAILABLE ? ErrorCode.AI_UNAVAILABLE : ErrorCode.AI_BAD_RESPONSE;
    }
}
