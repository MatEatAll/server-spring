package com.eatall.backend.web.dto.reportdto;

import io.swagger.v3.oas.annotations.media.ArraySchema;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.util.List;

public class ReportRequestDTO {

    @Getter
    @NoArgsConstructor
    @AllArgsConstructor
    @Schema(name = "ReportRequestDTO_Create", description = "신고하기 (#204)")
    public static class Create {
        @Schema(description = "신고 대상 종류: REVIEW, MARKER, MAP, USER (대소문자 무관). 없으면 VALIDATION400-1, 그 밖의 값 REPORT400-1",
                example = "REVIEW")
        @NotNull(message = "신고 대상 종류를 입력해야 합니다.")
        private String targetType;

        @Schema(description = "신고 대상 번호(리뷰 id·마커 id·지도 id·사용자 id). 없으면 VALIDATION400-1", example = "31")
        @NotNull(message = "신고 대상 번호를 입력해야 합니다.")
        private Long targetId;

        @Schema(description = "신고 이유: SPAM(광고·도배), ABUSE(욕설·비방·혐오), SEXUAL(음란·선정), VIOLENCE(폭력·위협), "
                + "ILLEGAL(불법 정보·위험한 행동), PRIVACY(개인정보 노출), FALSE_INFO(거짓 정보), OTHER(기타). 대소문자 무관. "
                + "없으면 VALIDATION400-1, 그 밖의 값 REPORT400-1", example = "ABUSE")
        @NotNull(message = "신고 이유를 입력해야 합니다.")
        private String reason;

        @Schema(description = "덧붙임 글(선택). 최대 500자(넘으면 VALIDATION400-4), 앞뒤 공백 제거, 빈 값이면 저장하지 않음",
                example = "욕설이 들어 있어요", nullable = true)
        @Size(max = 500, message = "덧붙임 글은 500자 이하여야 합니다.")
        private String detail;
    }

    @Getter
    @NoArgsConstructor
    @AllArgsConstructor
    @Schema(name = "ReportRequestDTO_Resolve", description = "관리자 신고 처리 (#204)")
    public static class Resolve {
        @Schema(description = "조치: REMOVE(내리기), REMOVE_PICTURES(사진만 내리기), DISMISS(문제없음, 기각). 대소문자 무관. "
                + "없으면 VALIDATION400-1, 그 밖의 값 REPORT400-1", example = "REMOVE")
        @NotNull(message = "처리 조치를 입력해야 합니다.")
        private String action;

        @ArraySchema(arraySchema = @Schema(description = "REMOVE_PICTURES로 리뷰 사진을 내릴 때 내릴 사진 주소(선택, 최대 20개). "
                + "파일명으로 맞추며 이 리뷰 사진이 아닌 주소는 무시. 없거나 빈 배열이면 그 리뷰 사진 전부. 다른 조치·대상에서는 무시",
                nullable = true))
        @Size(max = 20, message = "내릴 사진 주소는 20개까지 보낼 수 있습니다.")
        private List<String> pictureUrls;

        @Schema(description = "운영 메모(선택). 최대 500자(넘으면 VALIDATION400-4), 앞뒤 공백 제거. 같은 대상의 대기 신고 모두에 남음",
                example = "욕설", nullable = true)
        @Size(max = 500, message = "운영 메모는 500자 이하여야 합니다.")
        private String memo;
    }
}
