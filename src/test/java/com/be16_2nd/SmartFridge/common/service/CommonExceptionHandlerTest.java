package com.be16_2nd.SmartFridge.common.service;

import com.be16_2nd.SmartFridge.agent.exception.AgentActionException;
import com.be16_2nd.SmartFridge.common.exception.BusinessException;
import com.be16_2nd.SmartFridge.common.exception.ErrorCode;
import com.be16_2nd.SmartFridge.member.domain.SocialType;
import com.be16_2nd.SmartFridge.member.exception.SocialAccountConflictException;
import jakarta.persistence.EntityNotFoundException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.core.MethodParameter;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.validation.BeanPropertyBindingResult;
import org.springframework.validation.ObjectError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 처리하지 못한 예외가 응답에 내부 정보를 흘리지 않는지, 스프링 요청 오류가 500으로 바뀌지 않는지 확인한다.
 */
class CommonExceptionHandlerTest {

    private MockMvc mockMvc;

    @RestController
    static class FailingController {
        @GetMapping("/boom")
        String boom() {
            throw new IllegalStateException("could not execute statement; SQL [insert into member ...]; constraint [uk_email]");
        }

        @GetMapping("/npe")
        String npe() {
            String value = null;
            return value.trim();
        }

        @GetMapping("/social-conflict")
        String socialConflict() {
            throw new SocialAccountConflictException(SocialType.KAKAO);
        }

        @GetMapping("/business")
        String business() {
            throw new BusinessException(ErrorCode.MEMBER_NOT_FOUND);
        }

        @GetMapping("/business-message")
        String businessMessage() {
            throw new BusinessException(ErrorCode.INVALID_INPUT, "검색어는 50자 이하로 입력해 주세요.");
        }

        @GetMapping("/agent-expired")
        String agentExpired() {
            throw AgentActionException.expired();
        }

        @GetMapping("/internal-iae")
        String internalIllegalArgument() {
            throw new IllegalArgumentException("S3 업로드 실패");
        }

        @GetMapping("/entity-missing")
        String entityMissing() {
            throw new EntityNotFoundException("Unable to find com.be16_2nd.SmartFridge.member.domain.Member with id 1");
        }

        @GetMapping("/access-denied")
        String accessDenied() {
            throw new AccessDeniedException("Access Denied");
        }

        @GetMapping("/required")
        String required(@RequestParam String name) {
            return name;
        }
    }

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.standaloneSetup(new FailingController())
                .setControllerAdvice(new CommonExceptionHandler())
                .build();
    }

    @Test
    void 처리하지_못한_예외는_내부_메시지_대신_고정_문구로_응답한다() throws Exception {
        mockMvc.perform(get("/boom"))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.status_code").value(500))
                .andExpect(jsonPath("$.status_message").value(CommonExceptionHandler.INTERNAL_ERROR_MESSAGE))
                .andExpect(content().string(not(containsString("SQL"))));
    }

    @Test
    void 메시지가_없는_예외도_고정_문구로_응답한다() throws Exception {
        mockMvc.perform(get("/npe"))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.status_message").value(CommonExceptionHandler.INTERNAL_ERROR_MESSAGE));
    }

    @Test
    void 필수_파라미터가_없으면_400으로_응답한다() throws Exception {
        mockMvc.perform(get("/required"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status_code").value(400));
    }

    @Test
    void 지원하지_않는_메서드면_405로_응답한다() throws Exception {
        mockMvc.perform(post("/boom"))
                .andExpect(status().isMethodNotAllowed())
                .andExpect(jsonPath("$.status_code").value(405));
    }

    @Test
    void 다른_소셜계정으로_가입된_이메일이면_409와_기존_제공자를_응답한다() throws Exception {
        mockMvc.perform(get("/social-conflict"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status_code").value(409))
                .andExpect(jsonPath("$.status_message").value(containsString("카카오")))
                .andExpect(jsonPath("$.result.code").value(SocialAccountConflictException.CODE))
                .andExpect(jsonPath("$.result.provider").value("KAKAO"))
                .andExpect(jsonPath("$.result.providerName").value("카카오"));
    }

    @Test
    void 서비스_예외는_ErrorCode의_상태_코드_문구_코드로_응답한다() throws Exception {
        mockMvc.perform(get("/business"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status_code").value(404))
                .andExpect(jsonPath("$.status_message").value(ErrorCode.MEMBER_NOT_FOUND.getMessage()))
                .andExpect(jsonPath("$.code").value("MEMBER_NOT_FOUND"));
    }

    @Test
    void 서비스_예외에_문구를_넣으면_기본_문구_대신_그_문구로_응답한다() throws Exception {
        mockMvc.perform(get("/business-message"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status_message").value("검색어는 50자 이하로 입력해 주세요."))
                .andExpect(jsonPath("$.code").value("INVALID_INPUT"));
    }

    @Test
    void 도메인_예외도_BusinessException으로_처리된다() throws Exception {
        mockMvc.perform(get("/agent-expired"))
                .andExpect(status().isGone())
                .andExpect(jsonPath("$.code").value("AGENT_ACTION_EXPIRED"));
    }

    @Test
    void 스프링_요청_오류에는_code를_내려주지_않는다() throws Exception {
        mockMvc.perform(get("/required"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").doesNotExist());
    }

    @Test
    void 서비스_예외가_아닌_IllegalArgumentException은_내부_오류라_500과_고정_문구로_응답한다() throws Exception {
        mockMvc.perform(get("/internal-iae"))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.status_message").value(CommonExceptionHandler.INTERNAL_ERROR_MESSAGE))
                .andExpect(content().string(not(containsString("S3"))));
    }

    @Test
    void JPA가_행을_못_찾으면_엔티티_이름_없이_404로_응답한다() throws Exception {
        mockMvc.perform(get("/entity-missing"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("RESOURCE_NOT_FOUND"))
                .andExpect(content().string(not(containsString("com.be16_2nd"))));
    }

    @Test
    void 권한_없음은_403과_ACCESS_DENIED로_응답한다() throws Exception {
        mockMvc.perform(get("/access-denied"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("ACCESS_DENIED"))
                .andExpect(jsonPath("$.status_message").value(ErrorCode.ACCESS_DENIED.getMessage()));
    }

    @Test
    void 필드가_아닌_검증_오류도_500_없이_400과_그_문구로_응답한다() throws Exception {
        BeanPropertyBindingResult bindingResult = new BeanPropertyBindingResult(new Object(), "dto");
        bindingResult.addError(new ObjectError("dto", "시작일은 종료일보다 앞서야 해요."));
        MethodParameter parameter = new MethodParameter(FailingController.class.getDeclaredMethod("required", String.class), 0);

        ResponseEntity<?> response = new CommonExceptionHandler()
                .methodArgumentNotValidException(new MethodArgumentNotValidException(parameter, bindingResult));

        assertThat(response.getStatusCode().value()).isEqualTo(400);
        assertThat(response.getBody()).extracting("status_message", "code")
                .containsExactly("시작일은 종료일보다 앞서야 해요.", "INVALID_INPUT");
    }
}
