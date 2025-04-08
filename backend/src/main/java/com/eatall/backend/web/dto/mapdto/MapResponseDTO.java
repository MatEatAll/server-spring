package com.eatall.backend.web.dto.mapdto;

import com.eatall.backend.domain.enums.GroupCategory;
import com.eatall.backend.domain.enums.MapAuthority;
import com.eatall.backend.domain.enums.PlaceCategory;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

public class MapResponseDTO {

    @Getter
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class Create{
        private Long mapId;
        private String title;
        private String description;
        private Long createUserId;
        private LocalDateTime createdAt;
    }
}
