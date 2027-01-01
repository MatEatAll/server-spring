package com.eatall.backend.service;

import com.eatall.backend.apiPayload.ApiResponse;
import com.eatall.backend.domain.enums.ReportAction;
import com.eatall.backend.domain.enums.ReportReason;
import com.eatall.backend.domain.enums.ReportStatus;
import com.eatall.backend.domain.enums.ReportTargetType;
import com.eatall.backend.web.controller.ReportController;
import com.eatall.backend.web.dto.reportdto.ReportRequestDTO;
import com.eatall.backend.web.dto.reportdto.ReportResponseDTO;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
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
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

/**
 * #204 신고: 문자열 값 변환(대소문자·공백 무관)과 동시 신고 충돌 재시도.
 * 같은 (신고자, 종류, 대상)을 거의 동시에 두 번 보내면 늦은 쪽이 유일 제약에 걸린다 → 컨트롤러가 새 트랜잭션으로 한 번 더 처리해
 * 앞 요청이 저장한 행을 보고 D1(alreadyReported true)로 답한다(약관·차단 PR과 같은 방식).
 */
@DisplayName("신고 (#204)")
class 신고_테스트 {

    @Nested
    @DisplayName("값 변환")
    class 값_변환 {

        @Test
        @DisplayName("종류·이유·상태·조치는 앞뒤 공백을 빼고 대소문자를 가리지 않으며, 없는 값은 빈 값")
        void 대소문자_공백_무관() {
            assertThat(ReportTargetType.from(" review ")).contains(ReportTargetType.REVIEW);
            assertThat(ReportReason.from("false_info")).contains(ReportReason.FALSE_INFO);
            assertThat(ReportStatus.from("Dismissed")).contains(ReportStatus.DISMISSED);
            assertThat(ReportAction.from("remove_pictures")).contains(ReportAction.REMOVE_PICTURES);

            assertThat(ReportTargetType.from(null)).isEqualTo(Optional.empty());
            assertThat(ReportTargetType.from("")).isEmpty();
            assertThat(ReportReason.from("HATE")).isEmpty();
            assertThat(ReportAction.from("BAN")).isEmpty();
        }

        @Test
        @DisplayName("이유 이름은 설계 표의 8개이고 이 순서다(새 값은 뒤에만 붙임)")
        void 이유_목록() {
            assertThat(ReportReason.values()).extracting(Enum::name).containsExactly(
                    "SPAM", "ABUSE", "SEXUAL", "VIOLENCE", "ILLEGAL", "PRIVACY", "FALSE_INFO", "OTHER");
        }
    }

    @Nested
    @ExtendWith(MockitoExtension.class)
    @DisplayName("컨트롤러")
    class 컨트롤러 {

        @InjectMocks
        private ReportController controller;

        @Mock
        private ReportService reportService;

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

        private ReportRequestDTO.Create request() {
            return new ReportRequestDTO.Create("USER", 2L, "SPAM", null);
        }

        @Test
        @DisplayName("동시 신고로 유일 제약에 걸리면 한 번 더 처리해 성공(alreadyReported true)으로 답한다")
        void 동시_신고_유일제약_충돌은_다시_처리해_성공() {
            ReportResponseDTO.Create already = ReportResponseDTO.Create.builder()
                    .reportId(7L).alreadyReported(true).reportedAt(LocalDateTime.of(2026, 12, 30, 15, 0, 0)).build();
            given(reportService.report(eq(1L), any()))
                    .willThrow(new DataIntegrityViolationException("uk_report_reporter_target"))
                    .willReturn(already);

            ApiResponse<ReportResponseDTO.Create> response = controller.report(request());

            assertThat(response.getIsSuccess()).isTrue();
            assertThat(response.getResult().getReportId()).isEqualTo(7L);
            assertThat(response.getResult().getAlreadyReported()).isTrue();
            verify(reportService, times(2)).report(eq(1L), any());
        }

        @Test
        @DisplayName("다시 처리해도 충돌하면 예외를 그대로 낸다(재시도는 1번만)")
        void 두번째도_충돌하면_예외() {
            given(reportService.report(eq(1L), any()))
                    .willThrow(new DataIntegrityViolationException("first"))
                    .willThrow(new DataIntegrityViolationException("second"));

            assertThatThrownBy(() -> controller.report(request())).isInstanceOf(DataIntegrityViolationException.class);
            verify(reportService, times(2)).report(eq(1L), any());
        }
    }
}
