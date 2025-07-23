package com.eatall.backend.web.controller;

import com.eatall.backend.apiPayload.ApiResponse;
import com.eatall.backend.service.NaverSearchService;
import com.eatall.backend.web.dto.restaurantdto.RestaurantSearchResponseDTO;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springdoc.core.service.GenericParameterService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@Slf4j
@RestController
@RequiredArgsConstructor
@RequestMapping("api/restaurants")
@Tag(name = "음식점 검색", description = "네이버 지역 검색 API를 활용하여 음식점을 검색합니다.")
public class RestaurantSearchController {
    private final NaverSearchService naverSearchService;
    private final GenericParameterService parameterBuilder;

    @Operation(
            summary = "음식점 검색",
            description = "네이버 지역 검색 API를 사용하여 음식점을 검색합니다."
    )
    @GetMapping("/search")
    public ApiResponse<List<RestaurantSearchResponseDTO>> searchRestaurants(
            @Parameter(description = "검색할 음식점 이름 또는 키워드", example = "치킨집")
            @RequestParam String query) {
        log.info("[RestaurantSearchController - searchRestaurants] - 음식점 검색 요청 - 검색어: {}]", query);
        List<RestaurantSearchResponseDTO> searchResults = naverSearchService.searchRestaurants(query);

        log.info("[RestaurantSearchController - searchRestaurants] - 음식점 검색 완료 - 검색어: {}, 결과 개수: {}", query, searchResults.size());
        return ApiResponse.onSuccess(searchResults);
    }
}
