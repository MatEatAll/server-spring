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
        private Integer mapX;
        private Integer mapY;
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
        private Integer mapX;
        private Integer mapY;
        private Long createUserId;
        private String createUserName; // 생성자 이름
        private LocalDateTime createdAt;
        private LocalDateTime updatedAt;
    }
}
