package com.eatall.backend.web.dto.markerdto;

import com.eatall.backend.domain.enums.FoodType;
import lombok.*;

import java.time.LocalDateTime;

public class MarkerResponseDTO {

    @Getter
    @Builder
    @NoArgsConstructor(access = AccessLevel.PROTECTED)
    @AllArgsConstructor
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
        private LocalDateTime createdAt;
        private LocalDateTime updatedAt;
    }

    @Getter
    @Builder
    @NoArgsConstructor(access = AccessLevel.PROTECTED)
    @AllArgsConstructor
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
    public static class Restore {
        private Long markerId;
        private String markerName;
        private LocalDateTime restoredAt;
        private String message;
    }

    @Getter
    @Builder
    @NoArgsConstructor(access = AccessLevel.PROTECTED)
    @AllArgsConstructor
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
