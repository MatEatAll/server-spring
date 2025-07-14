package com.eatall.backend.web.dto.markerdto;

import com.eatall.backend.domain.enums.FoodType;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.*;

public class MarkerRequestDTO {

    @Getter
    @Builder
    @NoArgsConstructor(access = AccessLevel.PROTECTED)
    @AllArgsConstructor
    public static class Create {

        @NotNull(message = "지도 ID는 필수입니다.")
        private Long mapId;

        @NotNull(message = "음식점 이름은 필수입니다.")
        @Size(max = 100, message = "음식점 이름은 100자를 초과할 수 없습니다.")
        private String name;

        @NotNull(message = "음식 카테고리는 필수입니다.")
        private FoodType foodCategory;

        @Size(max = 120, message = "도로명 주소는 120자를 초과할 수 없습니다.")
        private String roadAddress;

        @NotNull(message = "X 좌표는 필수입니다.")
        private Integer mapX;

        @NotNull(message = "Y 좌표는 필수입니다.")
        private Integer mapY;
    }
}
