package com.be16_2nd.SmartFridge.common.exception;

import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;

/**
 * 서비스에서 일어나는 예외 상황 목록. 응답의 code 로 내려가 프론트가 문구 대신 코드로 상황을 구분할 수 있다.
 * - 상태 코드: 상황에 맞는 값을 쓴다. 예전과 달라진 것은 항목 옆에 예전 값을 적어 둔다
 * - 문구: 기본 문구. 개수·이름처럼 상황마다 달라지는 내용은 BusinessException(code, message) 로 덮어쓴다
 */
@Getter
@RequiredArgsConstructor
public enum ErrorCode {

    // 공통
    INVALID_INPUT(HttpStatus.BAD_REQUEST, "요청을 처리할 수 없어요. 입력한 내용을 확인해 주세요."),
    UNAUTHORIZED(HttpStatus.UNAUTHORIZED, "로그인이 필요해요."),
    ACCESS_DENIED(HttpStatus.FORBIDDEN, "접근 권한이 없어요."),
    RESOURCE_NOT_FOUND(HttpStatus.NOT_FOUND, "요청한 정보를 찾을 수 없어요."),
    INVALID_IMAGE(HttpStatus.BAD_REQUEST, "올릴 수 없는 이미지예요."),
    INVALID_TOKEN(HttpStatus.UNAUTHORIZED, "로그인 정보가 만료됐어요. 다시 로그인해 주세요."), // 예전 400 (만료·위조 토큰은 500)
    CONCURRENT_UPDATE(HttpStatus.CONFLICT, "다른 멤버가 먼저 수정하거나 정리했어요. 목록을 새로 고친 뒤 다시 시도해 주세요."),

    // 회원
    MEMBER_NOT_FOUND(HttpStatus.NOT_FOUND, "회원을 찾을 수 없어요."),
    ADMIN_NOT_FOUND(HttpStatus.NOT_FOUND, "등록되지 않은 관리자예요."),
    SOCIAL_EMAIL_REQUIRED(HttpStatus.BAD_REQUEST, "이메일 제공에 동의해야 로그인할 수 있어요."),
    SOCIAL_EMAIL_UNVERIFIED(HttpStatus.BAD_REQUEST, "인증된 이메일이 있는 계정으로만 가입할 수 있어요."),
    SOCIAL_LOGIN_NOT_ALLOWED(HttpStatus.BAD_REQUEST, "소셜 로그인을 사용할 수 없는 계정이에요."),
    EMAIL_ALREADY_REGISTERED(HttpStatus.CONFLICT, "이미 가입된 이메일이에요. 관리자에게 문의해 주세요."), // 예전 400
    SOCIAL_ACCOUNT_EXISTS(HttpStatus.CONFLICT, "이미 다른 소셜 계정으로 가입된 이메일이에요."),
    MEMBER_HAS_MANAGED_FRIDGE(HttpStatus.CONFLICT, "관리자인 냉장고가 있어요. 먼저 권한을 넘겨 주세요."), // 예전 400

    // 냉장고
    FRIDGE_NOT_FOUND(HttpStatus.NOT_FOUND, "냉장고를 찾을 수 없어요."),
    FRIDGE_MEMBER_NOT_FOUND(HttpStatus.NOT_FOUND, "냉장고 멤버를 찾을 수 없어요."),
    FRIDGE_ACCESS_DENIED(HttpStatus.FORBIDDEN, "이 냉장고에 접근할 권한이 없어요."),
    FRIDGE_MANAGER_ONLY(HttpStatus.FORBIDDEN, "냉장고 관리자만 할 수 있어요."),
    FRIDGE_MANAGER_CANNOT_LEAVE(HttpStatus.FORBIDDEN, "냉장고 관리자는 나갈 수 없어요. 먼저 권한을 넘겨 주세요."),
    FRIDGE_MANAGER_CANNOT_REMOVE_SELF(HttpStatus.BAD_REQUEST, "냉장고 관리자는 자기 자신을 내보낼 수 없어요."),
    FRIDGE_NAME_DUPLICATED(HttpStatus.CONFLICT, "이미 같은 이름의 냉장고가 있어요."), // 예전 400
    INVALID_INVITE_CODE(HttpStatus.NOT_FOUND, "유효하지 않은 초대 코드예요."),

    // 식품
    FOOD_NOT_FOUND(HttpStatus.NOT_FOUND, "식품을 찾을 수 없어요."),
    FOOD_NOT_IN_FRIDGE(HttpStatus.NOT_FOUND, "이 냉장고에 없는 식품이에요."), // 예전 400
    FOOD_NOT_EDITABLE(HttpStatus.FORBIDDEN, "다른 멤버의 비공유 식품은 수정하거나 삭제할 수 없어요."),
    FOOD_FINISH_RESULT_REQUIRED(HttpStatus.BAD_REQUEST, "처리 결과(소비 또는 폐기)를 선택해 주세요."),

    // 게시판
    POST_NOT_FOUND(HttpStatus.NOT_FOUND, "게시글을 찾을 수 없어요."),
    POST_NOT_IN_FRIDGE(HttpStatus.FORBIDDEN, "이 냉장고의 게시글이 아니에요."),
    POST_FORBIDDEN(HttpStatus.FORBIDDEN, "게시글을 수정하거나 삭제할 권한이 없어요."),
    COMMENT_NOT_FOUND(HttpStatus.NOT_FOUND, "댓글을 찾을 수 없어요."),
    COMMENT_FORBIDDEN(HttpStatus.FORBIDDEN, "댓글을 수정하거나 삭제할 권한이 없어요."),
    CATEGORY_NOT_FOUND(HttpStatus.BAD_REQUEST, "없는 카테고리예요."),
    NOTICE_MANAGER_ONLY(HttpStatus.FORBIDDEN, "공지사항은 냉장고 관리자만 작성하거나 고정할 수 있어요."),
    NOTICE_ONLY_PINNABLE(HttpStatus.BAD_REQUEST, "공지사항만 상단에 고정할 수 있어요."),
    PURCHASE_CATEGORY_LOCKED(HttpStatus.BAD_REQUEST, "공동구매 글은 카테고리를 바꿀 수 없어요."),

    // 채팅·공동구매
    CHAT_ROOM_NOT_FOUND(HttpStatus.NOT_FOUND, "채팅방을 찾을 수 없어요."),
    CHAT_PARTICIPANT_NOT_FOUND(HttpStatus.NOT_FOUND, "채팅방 참여자가 아니에요."),
    CHAT_ROOM_FORBIDDEN(HttpStatus.FORBIDDEN, "이 채팅방에 권한이 없어요."), // 예전 401
    CHAT_INVALID_ACCESS(HttpStatus.FORBIDDEN, "잘못된 접근이에요."), // 예전 400
    PURCHASE_CLOSED(HttpStatus.CONFLICT, "모집이 끝난 공동구매예요."), // 예전 400
    PURCHASE_FULL(HttpStatus.CONFLICT, "정원이 다 찼어요."), // 예전 400
    PURCHASE_OWNER_ONLY(HttpStatus.FORBIDDEN, "방장만 공동구매를 완료할 수 있어요."),

    // 문의
    INQUIRY_NOT_FOUND(HttpStatus.NOT_FOUND, "문의를 찾을 수 없어요."),
    INQUIRY_ANSWER_NOT_FOUND(HttpStatus.NOT_FOUND, "답변이 없어요."),
    INQUIRY_FORBIDDEN(HttpStatus.FORBIDDEN, "내 문의만 보거나 고칠 수 있어요."),
    INQUIRY_CONFLICT(HttpStatus.CONFLICT, "지금 상태에서는 할 수 없는 요청이에요."),

    // 알림
    NOTIFICATION_NOT_FOUND(HttpStatus.NOT_FOUND, "알림을 찾을 수 없어요."),

    // 레시피
    RECIPE_NOT_FOUND(HttpStatus.NOT_FOUND, "레시피를 찾을 수 없어요."),
    RECIPE_SOURCE_FAILED(HttpStatus.BAD_GATEWAY, "레시피 공공데이터를 받지 못했어요. 잠시 후 다시 시도해 주세요."),
    RECIPE_IMPORT_IN_PROGRESS(HttpStatus.CONFLICT, "레시피 적재가 이미 진행 중이에요. 끝난 뒤 다시 시도해 주세요."),

    // AI
    AI_UNAVAILABLE(HttpStatus.SERVICE_UNAVAILABLE, "AI를 잠시 쓸 수 없어요. 잠시 후 다시 시도해 주세요."),
    AI_BAD_RESPONSE(HttpStatus.BAD_GATEWAY, "AI 응답을 받지 못했어요. 잠시 후 다시 시도해 주세요."),
    AGENT_ACTION_NOT_FOUND(HttpStatus.NOT_FOUND, "제안을 찾을 수 없어요."),
    AGENT_ACTION_FORBIDDEN(HttpStatus.FORBIDDEN, "내가 받은 제안만 확인하거나 취소할 수 있어요."),
    AGENT_ACTION_ALREADY_PROCESSED(HttpStatus.CONFLICT, "이미 처리했거나 취소한 제안이에요."),
    AGENT_ACTION_EXPIRED(HttpStatus.GONE, "확인 시간이 지났어요. 다시 요청해 주세요."),
    AGENT_DAILY_LIMIT_EXCEEDED(HttpStatus.TOO_MANY_REQUESTS, "오늘은 AI 도우미를 모두 사용했어요. 내일 다시 이용해 주세요."),
    RECEIPT_DAILY_LIMIT_EXCEEDED(HttpStatus.TOO_MANY_REQUESTS, "오늘은 영수증 인식을 모두 사용했어요. 내일 다시 이용해 주세요.");

    private final HttpStatus status;
    private final String message;

    /** orElseThrow(ErrorCode.MEMBER_NOT_FOUND::exception) 처럼 쓴다 */
    public BusinessException exception() {
        return new BusinessException(this);
    }
}
