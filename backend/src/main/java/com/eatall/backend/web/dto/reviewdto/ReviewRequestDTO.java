package com.eatall.backend.web.dto.reviewdto;

import com.eatall.backend.domain.enums.ReviewTag;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.util.List;


public class ReviewRequestDTO {
    @Builder
    @Getter
    @Schema(name = "ReviewRequestDTO_Create", description = "리뷰 생성 요청")
    public static class Create {
        @Schema(description = "마커 ID", example = "1")
        @NotNull(message = "마커 ID는 필수입니다.")
        private Long markerId;

        // 글 필수 검사는 서비스가 한다(#229: 답·사진이 있으면 글 없이 저장). 이 DTO는 빌더로 만들어 검증 애너테이션이 실행되지 않았다
        @Schema(description = "리뷰 내용. 답(EAT_WAY·SEAT 제외)이나 사진이 있으면 없어도 된다(없으면 \"\" 저장)", example = "음식이 정말 '맛잇다!'")
        private String content;

        @Schema(description = "좋아요 여부", example = "true")
        private Boolean liked;

        @Schema(description = "싫어요 여부", example = "false")
        private Boolean disliked;

        @Schema(description = "선택한 리뷰 태그들. 이름(UNCOMFORTABLE_SPACE)과 번호(1)를 모두 받습니다. "
                + "1~7 비추천, 8~14 추천 태그. 리뷰의 추천·비추천과 태그 종류가 달라도 그대로 저장합니다.")
        private List<ReviewTag> tags;

        @Schema(description = "리뷰 이미지 URL들")
        private List<String> imageUrls;

        @Schema(description = "선택형 평가 답 (#229). null·없음은 답 없음")
        private List<AnswerItem> answers;
    }

    @Getter
    @Setter
    @Schema(name = "ReviewRequestDTO_Update", description = "리뷰 수정 요청")
    public static class Update {

        @Schema(description = "리뷰 내용. 수정 뒤 답(EAT_WAY·SEAT 제외)이나 사진이 남으면 비워도 된다(없으면 \"\" 저장). "
                + "글·답·사진이 모두 없으면 VALIDATION400-2 (#229, 전에는 항상 필수)", example = "수정된 리뷰 내용입니다.")
        private String content;

        @Schema(description = "좋아요 여부. 없으면 false로 저장(수정은 전체 교체)", example = "true")
        private Boolean liked;

        @Schema(description = "싫어요 여부. 없으면 false로 저장(수정은 전체 교체)", example = "false")
        private Boolean disliked;

        @Schema(description = "선택된 리뷰 태그들. 이름(UNCOMFORTABLE_SPACE)과 번호(1)를 모두 받습니다. "
                + "1~7 비추천, 8~14 추천 태그. 리뷰의 추천·비추천과 태그 종류가 달라도 그대로 저장합니다.")
        private List<ReviewTag> tags;

        @Schema(description = "리뷰 이미지 URL들")
        private List<String> imageUrls;

        @Schema(description = "선택형 평가 답 (#229). 없음·null = 저장된 답 그대로(구버전 앱), [] = 모두 삭제, "
                + "배열 = 그 내용으로 교체. 목록에서 빠진 질문·답도 이 리뷰에 이미 저장된 값과 같으면 받는다.")
        private List<AnswerItem> answers;
    }

    /**
     * 선택형 평가 답 한 개 (#229). 값은 영문 대문자(앞뒤 공백·대소문자는 맞춰 받고 대문자로 저장).
     * 모르는 질문 REVIEW400-3, 질문에 맞지 않는 답 REVIEW400-4, 같은 질문 두 번 REVIEW400-5.
     */
    @Getter
    @Setter
    @NoArgsConstructor
    @AllArgsConstructor
    @Schema(name = "ReviewRequestDTO_AnswerItem", description = "선택형 평가 답. question·answer 말고 다른 키를 넣으면 HTTP 400")
    public static class AnswerItem {
        @Schema(description = "질문: EAT_WAY(먹은 방법 VISIT·DELIVERY·TAKEOUT), PARKING(주차장 YES·NO), "
                + "ATMOSPHERE(분위기 BAD·NORMAL·GOOD), SEAT(자리 종류 BAR·STANDING·FLOOR), TABLE_SIZE(테이블 크기 NARROW·NORMAL·WIDE), "
                + "TABLE_GAP(옆자리 간격 NARROW·NORMAL·WIDE), VOICE(목소리 QUIET·NORMAL·LOUD), SERVICE(응대 BAD·GOOD, 작성자에게만 보임), "
                + "TASTE(맛 BAD·GOOD, 작성자에게만 보임), DISTANCE(앞사람과 거리 CLOSE·PROPER·FAR), LIGHTING(조명 DARK·SOFT·BRIGHT), "
                + "PACKAGING(담긴 상태 LEAKED·INTACT), AMOUNT(양 SMALL·NORMAL·LARGE)", example = "PARKING")
        private String question;

        @Schema(description = "답 (질문마다 고를 수 있는 값은 question 설명 참고)", example = "YES")
        private String answer;
    }
}
