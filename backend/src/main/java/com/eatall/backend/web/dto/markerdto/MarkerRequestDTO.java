package com.eatall.backend.web.dto.markerdto;

import com.eatall.backend.domain.enums.FoodType;
import jakarta.validation.constraints.NotBlank;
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

        @NotBlank(message = "음식점 이름은 필수입니다.")
        @Size(max = 100, message = "음식점 이름은 100자를 초과할 수 없습니다.")
        private String title;

        @NotBlank(message = "음식 카테고리는 필수입니다.")
        private String category;

        @NotBlank(message = "도로명 주소는 필수입니다.")
        @Size(max = 120, message = "도로명 주소는 120자를 초과할 수 없습니다.")
        private String roadAddress;

        @NotBlank(message = "X 좌표는 필수입니다.")
        private String mapx; // 네이버 api상에서 위도, 경도 좌표가 문자열로 수신됨

        @NotBlank(message = "Y 좌표는 필수입니다.")
        private String mapy;

        // 선택사항들
        private String telephone;
        private String address; // 지번 주소
    }
}
