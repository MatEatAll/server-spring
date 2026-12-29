package com.eatall.backend.service;

import com.eatall.backend.apiPayload.code.status.ErrorStatus;
import com.eatall.backend.apiPayload.exception.handler.UserExceptionHandler;
import com.eatall.backend.domain.entity.User;
import com.eatall.backend.domain.entity.UserTermsAgreement;
import com.eatall.backend.domain.enums.RoleType;
import com.eatall.backend.domain.enums.TermsType;
import com.eatall.backend.repository.UserRepository;
import com.eatall.backend.repository.UserTermsAgreementRepository;
import com.eatall.backend.web.dto.termsdto.TermsAgreementRequestDTO;
import com.eatall.backend.web.dto.termsdto.TermsAgreementResponseDTO;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

/**
 * #204 약관 동의 저장(안 T2). 판 문자열과 서버 시각을 저장하고, 같은 판 재전송은 처음 시각을 유지하며,
 * 판이 다르면 이력을 더하고 조회는 종류별 최신 1개만 준다. 없는 종류는 TERMS400-1.
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("약관 동의 저장·조회 (#204)")
class 약관_동의_테스트 {

    @InjectMocks
    private TermsAgreementService termsAgreementService;

    @Mock
    private UserTermsAgreementRepository termsAgreementRepository;

    @Mock
    private UserRepository userRepository;

    private User user;
    private final List<UserTermsAgreement> stored = new ArrayList<>();

    @BeforeEach
    void setUp() {
        user = User.builder().id(1L).nickname("약관").email("terms@test.local").roleName(RoleType.ROLE_USER).build();
    }

    private void givenUserAndStoredRows() {
        given(userRepository.findById(1L)).willReturn(Optional.of(user));
        given(termsAgreementRepository.findAllByUserId(1L)).willAnswer(inv -> new ArrayList<>(stored));
    }

    private void givenSaveAppends() {
        given(termsAgreementRepository.save(any(UserTermsAgreement.class))).willAnswer(inv -> {
            UserTermsAgreement saved = inv.getArgument(0);
            stored.add(saved);
            return saved;
        });
    }

    private static TermsAgreementRequestDTO.Agree request(String... typeAndVersion) {
        List<TermsAgreementRequestDTO.Item> items = new ArrayList<>();
        for (int i = 0; i < typeAndVersion.length; i += 2) {
            items.add(new TermsAgreementRequestDTO.Item(typeAndVersion[i], typeAndVersion[i + 1]));
        }
        return new TermsAgreementRequestDTO.Agree(items);
    }

    @Test
    @DisplayName("동의를 판 문자열과 서버 시각으로 저장하고 종류별 최신을 돌려준다 (만 14세 이상 포함)")
    void 약관_동의_저장_서버시각() {
        givenUserAndStoredRows();
        givenSaveAppends();
        LocalDateTime before = LocalDateTime.now();

        TermsAgreementResponseDTO.Agreements result = termsAgreementService.agree(1L, request(
                "TERMS_OF_SERVICE", "2027-01-01", "privacy_policy", " 1.0 ", "AGE_OVER_14", "1"));

        ArgumentCaptor<UserTermsAgreement> captor = ArgumentCaptor.forClass(UserTermsAgreement.class);
        verify(termsAgreementRepository, times(3)).save(captor.capture());
        assertThat(captor.getAllValues()).allSatisfy(row -> {
            assertThat(row.getUser()).isSameAs(user);
            assertThat(row.getAgreedAt()).isAfterOrEqualTo(before).isBeforeOrEqualTo(LocalDateTime.now());
        });
        assertThat(result.getAgreements())
                .extracting(TermsAgreementResponseDTO.Agreement::getType, TermsAgreementResponseDTO.Agreement::getVersion)
                .containsExactly(
                        org.assertj.core.groups.Tuple.tuple(TermsType.TERMS_OF_SERVICE, "2027-01-01"),
                        org.assertj.core.groups.Tuple.tuple(TermsType.PRIVACY_POLICY, "1.0"),
                        org.assertj.core.groups.Tuple.tuple(TermsType.AGE_OVER_14, "1"));
    }

    @Test
    @DisplayName("같은 종류·판을 다시 보내면 새 행 없이 처음 동의 시각을 그대로 준다")
    void 같은_판_재전송은_처음_시각_유지() {
        LocalDateTime first = LocalDateTime.of(2026, 12, 1, 9, 0, 0);
        stored.add(UserTermsAgreement.builder().id(10L).user(user)
                .termsType(TermsType.TERMS_OF_SERVICE).version("2027-01-01").agreedAt(first).build());
        givenUserAndStoredRows();

        TermsAgreementResponseDTO.Agreements result = termsAgreementService.agree(1L,
                request("TERMS_OF_SERVICE", "2027-01-01", "TERMS_OF_SERVICE", "2027-01-01"));

        verify(termsAgreementRepository, never()).save(any());
        assertThat(result.getAgreements()).hasSize(1);
        assertThat(result.getAgreements().get(0).getAgreedAt()).isEqualTo(first);
    }

    @Test
    @DisplayName("판이 다르면 새 행을 더하고 조회는 종류별 가장 최근 판만 준다")
    void 새_판은_이력_추가_최신만_조회() {
        LocalDateTime first = LocalDateTime.of(2026, 12, 1, 9, 0, 0);
        stored.add(UserTermsAgreement.builder().id(10L).user(user)
                .termsType(TermsType.PRIVACY_POLICY).version("1.0").agreedAt(first).build());
        givenUserAndStoredRows();
        givenSaveAppends();

        TermsAgreementResponseDTO.Agreements result = termsAgreementService.agree(1L, request("PRIVACY_POLICY", "1.1"));

        verify(termsAgreementRepository, times(1)).save(any());
        assertThat(stored).hasSize(2);
        assertThat(result.getAgreements()).hasSize(1);
        assertThat(result.getAgreements().get(0).getVersion()).isEqualTo("1.1");
        assertThat(result.getAgreements().get(0).getAgreedAt()).isAfter(first);
    }

    @Test
    @DisplayName("없는 약관 종류가 하나라도 있으면 TERMS400-1이고 아무것도 저장하지 않는다")
    void 없는_종류_TERMS400_1() {
        given(userRepository.findById(1L)).willReturn(Optional.of(user));

        assertThatThrownBy(() -> termsAgreementService.agree(1L,
                request("TERMS_OF_SERVICE", "1", "MARKETING", "1")))
                .isInstanceOf(UserExceptionHandler.class)
                .satisfies(e -> assertThat(((UserExceptionHandler) e).getErrorReason().getCode())
                        .isEqualTo(ErrorStatus.TERMS_TYPE_INVALID.getCode()));
        assertThat(ErrorStatus.TERMS_TYPE_INVALID.getCode()).isEqualTo("TERMS400-1");
        verify(termsAgreementRepository, never()).save(any());
    }

    @Test
    @DisplayName("없거나 탈퇴한 사용자면 USER400-1")
    void 없는_사용자_USER400_1() {
        given(userRepository.findById(1L)).willReturn(Optional.empty());

        assertThatThrownBy(() -> termsAgreementService.agree(1L, request("TERMS_OF_SERVICE", "1")))
                .isInstanceOf(UserExceptionHandler.class)
                .satisfies(e -> assertThat(((UserExceptionHandler) e).getErrorReason().getCode()).isEqualTo("USER400-1"));
        assertThatThrownBy(() -> termsAgreementService.getMyAgreements(1L))
                .isInstanceOf(UserExceptionHandler.class);
        verify(termsAgreementRepository, never()).save(any());
    }

    @Test
    @DisplayName("동의 기록이 없으면 빈 목록")
    void 기록_없으면_빈_목록() {
        givenUserAndStoredRows();

        assertThat(termsAgreementService.getMyAgreements(1L).getAgreements()).isEmpty();
    }
}
