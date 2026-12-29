package com.eatall.backend.web.dto.markerdto;

import com.eatall.backend.domain.enums.FoodType;
import com.fasterxml.jackson.annotation.JsonFormat;
import lombok.*;

import java.time.LocalDateTime;
import io.swagger.v3.oas.annotations.media.Schema;

public class MarkerResponseDTO {

    @Getter
    @Builder
    @NoArgsConstructor(access = AccessLevel.PROTECTED)
    @AllArgsConstructor
    @Schema(name = "MarkerResponseDTO_Create")
    public static class Create { // 생성 확인

        private Long markerId;
        private Long mapId;
        private String name;
        private FoodType foodCategory;
        private String roadAddress;
        private Long mapX;
        private Long mapY;
        private Long createUserId;
        private LocalDateTime createdAt;
    }

    @Getter
    @Builder
    @NoArgsConstructor(access = AccessLevel.PROTECTED)
    @AllArgsConstructor
    @Schema(name = "MarkerResponseDTO_Info")
    public static class Info { // 상세

        private Long markerId;
        private Long mapId;
        private String mapTitle; // 지도 제목
        private String name;
        private FoodType foodCategory;
        private String roadAddress;
        private Long mapX;
        private Long mapY;
        private Long createUserId;
        private String createUserName; // 생성자 이름
        private Long reviewCount;
        private Long totalLikeCount;
        private Long totalDislikeCount;
        @JsonFormat(shape = JsonFormat.Shape.STRING, pattern = "yyyy.MM.dd", timezone = "Asia/Seoul")
        private LocalDateTime createdAt;
        @JsonFormat(shape = JsonFormat.Shape.STRING, pattern = "yyyy.MM.dd", timezone = "Asia/Seoul")
        private LocalDateTime updatedAt;
    }

    @Getter
    @Builder
    @NoArgsConstructor(access = AccessLevel.PROTECTED)
    @AllArgsConstructor
    @Schema(name = "MarkerResponseDTO_Delete")
    public static class Delete {
        private Long markerId;
        private String deletionType; // SOFT_DELETE, HARD_DELETE
        private String message;
        private Long reviewCount;
        private LocalDateTime restorableUntil;
    }

    @Getter
    @Builder
    @NoArgsConstructor(access = AccessLevel.PROTECTED)
    @AllArgsConstructor
    @Schema(name = "MarkerResponseDTO_Restore")
    public static class Restore {
        private Long markerId;
        private String markerName;
        private String message;
        private LocalDateTime restoredAt;
    }

    @Getter
    @Builder
    @NoArgsConstructor(access = AccessLevel.PROTECTED)
    @AllArgsConstructor
    @Schema(name = "MarkerResponseDTO_DeletedInfo")
    public static class DeletedInfo {
        @Schema(description = "마커 ID")
        private Long markerId;
        @Schema(description = "마커 이름")
        private String markerName;
        @Schema(description = "도로명 주소 (없으면 지번 주소)")
        private String roadAddress;
        @Schema(description = "삭제 시각")
        private LocalDateTime deletedAt;
        @Schema(description = "복구 가능 기한 (삭제 시각 + 30일)")
        private LocalDateTime restorableUntil;
        @Schema(description = "지금 이 마커에 남아 있는 리뷰 수 (0 이상). 마커를 삭제해도 리뷰는 지워지지 않는다. "
                + "삭제 뒤 리뷰 작성자가 리뷰를 지우면 줄어들어 삭제 당시 수보다 작을 수 있다", example = "3")
        private Long reviewCount;
        @Schema(description = "삭제 사유. 현재 항상 null (서버가 삭제 사유를 받거나 저장하지 않는 예약 필드)", nullable = true)
        private String deletionReason;
        @Schema(description = "마커가 속한 지도 ID", example = "7")
        private Long mapId;
        @Schema(description = "마커가 속한 지도 이름 (조회 시점의 지도 이름)", example = "회사 점심 지도")
        private String mapTitle;
        @Schema(description = "음식 종류 (지도 마커 목록 GET /api/markers/map/{mapId}의 foodCategory와 같은 값·형식, enum 이름). 없으면 null",
                nullable = true, example = "KOREAN")
        private FoodType foodCategory;
    }


}
