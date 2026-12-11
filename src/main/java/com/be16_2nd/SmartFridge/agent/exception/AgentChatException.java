package com.be16_2nd.SmartFridge.agent.exception;

import com.be16_2nd.SmartFridge.common.exception.BusinessException;
import com.be16_2nd.SmartFridge.common.exception.ErrorCode;

/**
 * 에이전트 채팅을 쓸 수 없는 상태 (하루 사용 횟수 초과 429).
 */
public class AgentChatException extends BusinessException {
    private AgentChatException(ErrorCode errorCode, String message) {
        super(errorCode, message);
    }

    public static AgentChatException dailyLimitExceeded(int limit) {
        return new AgentChatException(ErrorCode.AGENT_DAILY_LIMIT_EXCEEDED,
                "오늘은 AI 도우미를 " + limit + "번 모두 사용했어요. 내일 다시 이용해 주세요.");
    }
}
