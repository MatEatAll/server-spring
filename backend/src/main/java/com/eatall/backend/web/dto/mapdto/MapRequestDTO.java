package com.eatall.backend.web.dto.mapdto;

import com.eatall.backend.domain.enums.GroupCategory;
import com.eatall.backend.domain.enums.MapAuthority;
import com.eatall.backend.domain.enums.PlaceCategory;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

public class MapRequestDTO {
    @Getter
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class Create{
        private String title;
        private String description;
        private GroupCategory groupCategory;
        private PlaceCategory locationCategory;
        private MapAuthority defaultAuthority;
    }

    @Getter
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class UpdateTitle {
        private String title;
    }

    @Getter
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class UpdateDescription {
        private String description;
    }
}
