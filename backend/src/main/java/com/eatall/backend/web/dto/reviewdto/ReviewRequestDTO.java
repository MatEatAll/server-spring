package com.eatall.backend.web.dto.reviewdto;

import com.eatall.backend.domain.enums.ReviewTag;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Builder;
import lombok.Getter;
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

        @Schema(description = "리뷰 내용", example = "음식이 정말 '맛잇다!'")
        @NotBlank(message = "리뷰 내용은 필수입니다.")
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
    }

    @Getter
    @Setter
    @Schema(name = "ReviewRequestDTO_Update", description = "리뷰 수정 요청")
    public static class Update {

        @Schema(description = "리뷰 내용", example = "수정된 리뷰 내용입니다.")
        @NotBlank(message = "리뷰 내용은 필수입니다.")
        private String content;

        @Schema(description = "좋아요 여부", example = "true")
        private Boolean liked;

        @Schema(description = "싫어요 여부", example = "false")
        private Boolean disliked;

        @Schema(description = "선택된 리뷰 태그들. 이름(UNCOMFORTABLE_SPACE)과 번호(1)를 모두 받습니다. "
                + "1~7 비추천, 8~14 추천 태그. 리뷰의 추천·비추천과 태그 종류가 달라도 그대로 저장합니다.")
        private List<ReviewTag> tags;

        @Schema(description = "리뷰 이미지 URL들")
        private List<String> imageUrls;
    }
}
