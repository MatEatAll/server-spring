package com.eatall.backend.web.dto.termsdto;

import io.swagger.v3.oas.annotations.media.ArraySchema;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.util.List;

public class TermsAgreementRequestDTO {

    @Getter
    @NoArgsConstructor
    @AllArgsConstructor
    @Schema(name = "TermsAgreementRequestDTO_Agree", description = "동의한 약관 목록 (#204)")
    public static class Agree {
        @ArraySchema(arraySchema = @Schema(description = "동의한 약관. 1~10개. 비었으면 VALIDATION400-3, 10개 초과 VALIDATION400-4"))
        @NotEmpty(message = "동의한 약관을 하나 이상 보내야 합니다.")
        @Size(max = 10, message = "약관 동의는 한 번에 10개까지 보낼 수 있습니다.")
        @Valid
        private List<@NotNull(message = "약관 동의 항목이 비어 있습니다.") Item> agreements;
    }

    @Getter
    @NoArgsConstructor
    @AllArgsConstructor
    @Schema(name = "TermsAgreementRequestDTO_Item")
    public static class Item {
        @Schema(description = "약관 종류. TERMS_OF_SERVICE(이용약관), PRIVACY_POLICY(개인정보 처리방침), "
                + "AGE_OVER_14(만 14세 이상 확인). 대소문자 무관. 그 밖의 값은 TERMS400-1",
                example = "TERMS_OF_SERVICE")
        @NotBlank(message = "약관 종류를 입력해야 합니다.")
        private String type;

        @Schema(description = "동의한 약관 판(앱이 정한 문자열, 예: 시행일이나 1.0). 1~50자, 앞뒤 공백은 빼고 저장. "
                + "빈 값 VALIDATION400-2, 50자 초과 VALIDATION400-4", example = "2027-01-01")
        @NotBlank(message = "약관 판을 입력해야 합니다.")
        @Size(max = 50, message = "약관 판은 50자 이하여야 합니다.")
        private String version;
    }
}
