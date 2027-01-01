package com.eatall.backend.web.dto.reviewdto;

import com.eatall.backend.domain.enums.ReviewTag;
import com.eatall.backend.web.dto.userdto.UserResponseDTO;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;
import java.util.List;

public class ReviewResponseDTO {
    @Getter
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    @Schema(name = "ReviewResponseDTO_Create", description = "리뷰 생성 응답")
    public static class Create {

        @Schema(description = "생성된 리뷰 ID", example = "1")
        private Long reviewId;

        @Schema(description = "마커 ID", example = "1")
        private Long markerId;

        @Schema(description = "리뷰 내용", example = "음식이 정말 맛있었어요!")
        private String content;

        @Schema(description = "좋아요 여부", example = "true")
        private Boolean liked;

        @Schema(description = "싫어요 여부", example = "false")
        private Boolean disliked;

        @Schema(description = "선택된 태그들")
        private List<ReviewTag> tags;

        @Schema(description = "리뷰 이미지 URL들")
        private List<String> imageUrls;

        @Schema(description = "생성 시간")
        private LocalDateTime createdAt;

        @Schema(description = "선택형 평가 답 (#229). 없으면 []. 순서는 질문 목록 순(EAT_WAY → … → AMOUNT), 목록에서 빠진 옛 질문은 뒤에 이름 순")
        private List<Answer> answers;
    }

    @Getter
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    @Schema(name = "ReviewResponseDTO_Info", description = "리뷰 상세 정보")
    public static class Info {

        @Schema(description = "리뷰 ID", example = "1")
        private Long reviewId;

        @Schema(description = "마커 ID", example = "1")
        private Long markerId;

        @Schema(description = "마커 이름", example = "버거킹 강남점")
        private String markerName;

        @Schema(description = "작성자 ID", example = "1")
        private Long userId;

        @Schema(description = "작성자 닉네임", example = "맛집탐험가")
        private String userNickname;

        @Schema(description = "리뷰 내용", example = "음식이 정말 맛있었어요!")
        private String content;

        @Schema(description = "좋아요 여부", example = "true")
        private Boolean liked;

        @Schema(description = "싫어요 여부", example = "false")
        private Boolean disliked;

        @Schema(description = "선택된 태그들")
        private List<ReviewTag> tags;

        @Schema(description = "리뷰 이미지 URL들")
        private List<String> imageUrls;

        @Schema(description = "생성 시간")
        private LocalDateTime createdAt;

        @Schema(description = "수정 시간")
        private LocalDateTime updatedAt;

        @Schema(description = "작성자 프로필 사진 (지도 멤버 응답의 profileImage와 같은 형태). 탈퇴한 작성자면 null")
        private UserResponseDTO.ProfileImageInfo profileImage;

        @Schema(description = "선택형 평가 답 (#229). 없으면 []. TASTE·SERVICE는 리뷰 작성자 본인이 볼 때만 들어간다. "
                + "순서는 질문 목록 순(EAT_WAY → … → AMOUNT), 목록에서 빠진 옛 질문·답도 그대로 뒤에 이름 순")
        private List<Answer> answers;
    }

    @Getter
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    @Schema(name = "ReviewResponseDTO_MarkerReviews", description = "마커별 리뷰 목록 조회")
    public static class MarkerReviews {

        @Schema(description = "마커 ID", example = "1")
        private Long markerId;

        @Schema(description = "마커 이름", example = "버거킹 강남점")
        private String markerName;

        @Schema(description = "총 리뷰 개수", example = "15")
        private Long totalReviews;

        @Schema(description = "리뷰 목록")
        private List<Info> reviews;
    }

    @Getter
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    @Schema(name = "ReviewResponseDTO_Answer", description = "선택형 평가 답 (#229). 앱이 모르는 질문·답은 건너뛰고 보여 주세요")
    public static class Answer {

        @Schema(description = "질문", example = "PARKING")
        private String question;

        @Schema(description = "답", example = "YES")
        private String answer;
    }
}
