package com.eatall.backend.web.controller;

import com.eatall.backend.apiPayload.ApiResponse;
import com.eatall.backend.domain.enums.TermsType;
import com.eatall.backend.service.TermsAgreementService;
import com.eatall.backend.web.dto.termsdto.TermsAgreementRequestDTO;
import com.eatall.backend.web.dto.termsdto.TermsAgreementResponseDTO;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;

import java.time.LocalDateTime;
import java.util.Collections;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

/**
 * #204 약관 동의: 같은 (사용자, 종류, 판)을 거의 동시에 두 번 보내면(가입 직후 저장과 앱 시작 때 저장이 겹침)
 * 늦은 쪽 저장이 유일 제약(uk_user_terms_agreement_user_type_version)에 걸린다.
 * 전역 예외 처리에 이 예외가 없어 Spring 기본 500이 되던 것을, 한 번 더 저장해(앞 요청이 커밋한 행을 보고 멱등 처리)
 * 성공으로 답하게 한다.
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("약관 동의 동시 저장 (#204)")
class 약관_동의_동시_저장_테스트 {

    @InjectMocks
    private TermsAgreementController controller;

    @Mock
    private TermsAgreementService termsAgreementService;

    private final TermsAgreementRequestDTO.Agree request = new TermsAgreementRequestDTO.Agree(
            List.of(new TermsAgreementRequestDTO.Item("TERMS_OF_SERVICE", "2027-01-01")));

    @BeforeEach
    void setAuthenticatedUserId() {
        SecurityContext context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(new UsernamePasswordAuthenticationToken(1L, null, Collections.emptyList()));
        SecurityContextHolder.setContext(context);
    }

    @AfterEach
    void clearContext() {
        SecurityContextHolder.clearContext();
    }

    @Test
    @DisplayName("동시에 보낸 같은 동의가 유일 제약에 걸리면 한 번 더 저장해 성공으로 답한다")
    void 동시_저장_유일제약_충돌은_다시_저장해_성공() {
        LocalDateTime first = LocalDateTime.of(2026, 12, 29, 16, 0, 0);
        TermsAgreementResponseDTO.Agreements saved = TermsAgreementResponseDTO.Agreements.builder()
                .agreements(List.of(TermsAgreementResponseDTO.Agreement.builder()
                        .type(TermsType.TERMS_OF_SERVICE).version("2027-01-01").agreedAt(first).build()))
                .build();
        given(termsAgreementService.agree(eq(1L), eq(request)))
                .willThrow(new DataIntegrityViolationException("uk_user_terms_agreement_user_type_version"))
                .willReturn(saved);

        ApiResponse<TermsAgreementResponseDTO.Agreements> response = controller.agree(request);

        assertThat(response.getIsSuccess()).isTrue();
        assertThat(response.getResult().getAgreements()).hasSize(1);
        assertThat(response.getResult().getAgreements().get(0).getAgreedAt()).isEqualTo(first);
        verify(termsAgreementService, times(2)).agree(1L, request);
    }

    @Test
    @DisplayName("다시 저장해도 또 충돌하면 더 반복하지 않고 예외를 그대로 낸다(한 번만 다시 시도)")
    void 두번째도_충돌하면_예외() {
        given(termsAgreementService.agree(eq(1L), eq(request)))
                .willThrow(new DataIntegrityViolationException("first"))
                .willThrow(new DataIntegrityViolationException("second"));

        assertThatThrownBy(() -> controller.agree(request))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessage("second");
        verify(termsAgreementService, times(2)).agree(1L, request);
    }
}
