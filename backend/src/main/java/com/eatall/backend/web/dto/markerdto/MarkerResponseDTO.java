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
        private Long markerId;
        private String markerName;
        private String roadAddress;
        private LocalDateTime deletedAt;
        private LocalDateTime restorableUntil;
        private Long reviewCount;
        private String deletionReason;
    }


}
