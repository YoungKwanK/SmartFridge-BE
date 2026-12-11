package com.be16_2nd.SmartFridge.agent.exception;

import com.be16_2nd.SmartFridge.common.exception.BusinessException;
import com.be16_2nd.SmartFridge.common.exception.ErrorCode;

/**
 * 제안을 확인·취소할 수 없는 상태일 때 (이미 처리됨 409, 유효 시간 지남 410).
 */
public class AgentActionException extends BusinessException {
    private AgentActionException(ErrorCode errorCode) {
        super(errorCode);
    }

    public static AgentActionException alreadyProcessed() {
        return new AgentActionException(ErrorCode.AGENT_ACTION_ALREADY_PROCESSED);
    }

    public static AgentActionException expired() {
        return new AgentActionException(ErrorCode.AGENT_ACTION_EXPIRED);
    }
}
