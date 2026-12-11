package com.be16_2nd.SmartFridge.common.exception;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 예전에 어색하던 상태 코드를 바로잡은 항목을 고정한다.
 */
class ErrorCodeTest {

    @Test
    void 채팅방_권한이_없으면_401이_아니라_403이다() {
        // 401이면 프론트 axios 인터셉터가 토큰을 재발급하고 같은 요청을 다시 보낸다
        assertThat(ErrorCode.CHAT_ROOM_FORBIDDEN.getStatus()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(ErrorCode.CHAT_INVALID_ACCESS.getStatus()).isEqualTo(HttpStatus.FORBIDDEN);
    }

    @Test
    void 이미_있는_상태와_부딪히면_409다() {
        assertThat(ErrorCode.FRIDGE_NAME_DUPLICATED.getStatus()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(ErrorCode.EMAIL_ALREADY_REGISTERED.getStatus()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(ErrorCode.MEMBER_HAS_MANAGED_FRIDGE.getStatus()).isEqualTo(HttpStatus.CONFLICT);
    }

    @Test
    void 냉장고에_없는_식품은_404다() {
        assertThat(ErrorCode.FOOD_NOT_IN_FRIDGE.getStatus()).isEqualTo(HttpStatus.NOT_FOUND);
    }

    @Test
    void 재발급_토큰이_잘못되면_다시_로그인하라는_401이다() {
        // 프론트 axios 인터셉터가 재발급 요청의 401에서 멈추지 않게 고친 뒤 바꿈 (SmartFridge-FE#79)
        assertThat(ErrorCode.INVALID_TOKEN.getStatus()).isEqualTo(HttpStatus.UNAUTHORIZED);
    }

    @Test
    void 공동구매_모집_마감과_정원_초과는_409다() {
        // 프론트 참여 창이 409를 "이미 참여 중"으로 보여 주던 분기를 없앤 뒤 바꿈 (SmartFridge-FE#79)
        assertThat(ErrorCode.PURCHASE_CLOSED.getStatus()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(ErrorCode.PURCHASE_FULL.getStatus()).isEqualTo(HttpStatus.CONFLICT);
    }
}
