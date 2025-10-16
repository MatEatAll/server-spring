package com.eatall.backend.web.dto.restaurantdto;

import com.eatall.backend.domain.enums.FoodType;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.*;

import java.util.List;

@Getter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class RestaurantSearchResponseDTO {
    @Schema(description = "음식점 이름", example = "맛있는 치킨집")
    private String title;

    @Schema(description = "업종 분류", example = "KOREAN")
    private FoodType category;

    @Schema(description = "네이버 원본 카테고리를 꺾쇠(>) 기준으로 분리한 해시태그 목록", example = "[\"음식점\", \"이탈리아음식\"]")
    private List<String> hashTags;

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
