package com.eatall.backend.web.dto.termsdto;

import com.eatall.backend.domain.enums.TermsType;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;
import java.util.List;

public class TermsAgreementResponseDTO {

    @Getter
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    @Schema(name = "TermsAgreementResponseDTO_Agreements", description = "내 약관 동의 (#204)")
    public static class Agreements {
        @Schema(description = "약관 종류별 가장 최근 동의 1개씩. 순서는 TERMS_OF_SERVICE, PRIVACY_POLICY, AGE_OVER_14. "
                + "동의한 적 없는 종류는 빠지고, 하나도 없으면 빈 배열")
        private List<Agreement> agreements;
    }

    @Getter
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    @Schema(name = "TermsAgreementResponseDTO_Agreement")
    public static class Agreement {
        @Schema(description = "약관 종류")
        private TermsType type;

        @Schema(description = "동의한 약관 판", example = "2027-01-01")
        private String version;

        @Schema(description = "그 판에 처음 동의한 서버 시각(시간대 표시 없는 ISO-8601, 소수 초가 붙을 수 있음)",
                example = "2026-12-29T15:20:11")
        private LocalDateTime agreedAt;
    }
}
