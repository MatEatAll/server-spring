package com.eatall.backend.web.dto.restaurantdto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Getter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class RestaurantSearchResponseDTO {
    @Schema(description = "음식점 이름", example = "맛있는 치킨집")
    private String title;

    @Schema(description = "업종 분류", example = "음식점>치킨")
    private String category;

    @Schema(description = "지번 주소", example = "서울특별시 강남구 역삼동 123-45")
    private String address;

    @Schema(description = "도로명 주소", example = "서울특별시 강남구 테헤란로 123")
    private String roadAddress;

    @Schema(description = "X 좌표 (경도)", example = "1270500000")
    private String mapx;

    @Schema(description = "Y 좌표 (위도)", example = "375000000")
    private String mapy;

    @Schema(description = "전화번호", example = "02-1234-5678")
    private String telephone;
}
