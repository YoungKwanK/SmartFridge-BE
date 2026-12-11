package com.be16_2nd.SmartFridge.common.exception;

import lombok.Getter;
import org.springframework.http.HttpStatus;

/**
 * 서비스 규칙을 어긴 요청. CommonExceptionHandler 가 ErrorCode 의 상태 코드와 코드, 이 예외의 문구로 응답한다.
 * 문구는 사용자에게 그대로 보이므로 내부 정보(SQL·클래스 이름)를 담지 않는다.
 */
@Getter
public class BusinessException extends RuntimeException {

    private final ErrorCode errorCode;

    public BusinessException(ErrorCode errorCode) {
        this(errorCode, errorCode.getMessage());
    }

    public BusinessException(ErrorCode errorCode, String message) {
        super(message);
        this.errorCode = errorCode;
    }

    public BusinessException(ErrorCode errorCode, String message, Throwable cause) {
        super(message, cause);
        this.errorCode = errorCode;
    }

    public HttpStatus getStatus() {
        return errorCode.getStatus();
    }
}
