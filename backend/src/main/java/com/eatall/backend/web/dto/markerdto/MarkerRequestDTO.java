package com.eatall.backend.web.dto.markerdto;

import com.eatall.backend.domain.enums.FoodType;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.*;

public class MarkerRequestDTO {

    @Getter
    @Builder
    @NoArgsConstructor(access = AccessLevel.PROTECTED)
    @AllArgsConstructor
    @Schema(name = "MarkerRequestDTO_Create")
    public static class Create {

        @NotNull(message = "지도 ID는 필수입니다.")
        @Schema(description = "마커를 추가할 지도의 ID", example = "1")
        private Long mapId;

        @NotBlank(message = "음식점 이름은 필수입니다.")
        @Size(max = 100, message = "음식점 이름은 100자를 초과할 수 없습니다.")
        @Schema(description = "음식점 이름", example = "아빠가만든스파게티 중곡점")
        private String title;

        @NotNull(message = "음식 카테고리는 필수입니다.")
        @Schema(description = "음식 카테고리", example = "4")
        private FoodType category;

        @NotBlank(message = "도로명 주소는 필수입니다.")
        @Size(max = 120, message = "도로명 주소는 120자를 초과할 수 없습니다.")
        @Schema(description = "도로명 주소", example = "서울특별시 광진구 면목로 170-1")
        private String roadAddress;

        @NotNull(message = "X 좌표는 필수입니다.")
        @Schema(description = "경도(X 좌표). 소수점을 포함하는 숫자 형식입니다.", example = "1270827520")
        private Long mapx; // 네이버 api상에서 위도, 경도 좌표가 문자열로 수신됨

        @NotNull(message = "Y 좌표는 필수입니다.")
        @Schema(description = "위도(Y 좌표). 소수점을 포함하는 숫자 형식입니다.", example = "375683420")
        private Long mapy;

        @Schema(description = "음식점 전화번호 (선택 사항)", example = "02-1234-5678", requiredMode = Schema.RequiredMode.NOT_REQUIRED)
        private String telephone;

        @Schema(description = "지번 주소 (선택 사항)", example = "서울특별시 광진구 중곡동 169-31", requiredMode = Schema.RequiredMode.NOT_REQUIRED)
        private String address; // 지번 주소
    }
}
