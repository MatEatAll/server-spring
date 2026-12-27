package com.eatall.backend.service;

import com.eatall.backend.apiPayload.code.status.ErrorStatus;
import com.eatall.backend.apiPayload.exception.handler.SocialExceptionHandler;
import com.eatall.backend.util.FoodCategoryMapper;
import com.eatall.backend.util.HtmlTextUtil;
import com.eatall.backend.web.dto.restaurantdto.RestaurantSearchResponseDTO;
import com.eatall.backend.web.dto.socialdto.response.NaverApiResponseDTO;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.reactive.function.client.WebClient;
import java.util.List;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class NaverSearchService {

    @Value("${social.naver.client-id}")
    private String clientId;

    @Value("${social.naver.client-secret}")
    private String clientSecret;

    private final ObjectMapper objectMapper;

    private final WebClient webClient = WebClient.builder()
            .baseUrl("https://openapi.naver.com")
            .build();

    public List<RestaurantSearchResponseDTO> searchRestaurants(String query) {
        log.info("[NaverSearchService-searchRestaurants] 네이버 검색 api 호출 - 검색어: {}", query);

        try {
            String responseBody = webClient.get()
                    .uri(uriBuilder -> uriBuilder
                            .path("/v1/search/local.json")  // 패스 추가
                            .queryParam("query", query)
                            .queryParam("display", 5) // 최대 5개 결과
                            .queryParam("start", 1) // 검색 시작 위치
                            .queryParam("sort", "sim") // 검색어 유사도순 정렬
                            .build())
                        .header("X-Naver-Client-Id", clientId)
                        .header("X-Naver-Client-Secret", clientSecret)
                        .retrieve()
                        .bodyToMono(String.class)
                        .doOnSuccess(result -> log.info("[NaverSearchService-searchRestaurants] 네이버 검색 api 호출 성공 - 응답 길이: {}", result.length()))
                        .block();

                    log.info("네이버 API 원본 응답: {}", responseBody);

                    return toRestaurantDTOs(responseBody);
        } catch (JsonProcessingException e) {
            log.error("[NaverSearchService-searchRestaurants] 네이버 API 응답 파싱 에러", e);
            throw new SocialExceptionHandler(ErrorStatus.NAVER_RESPONSE_PARSE_FAILED);
        } catch (Exception e) {
            log.error("[NaverSearchService-searchRestaurants] 네이버 API 호출 에러", e);
            throw new SocialExceptionHandler(ErrorStatus.NAVER_API_CALL_FAILED);
        }
    }

    // 네이버 API 원본 응답(JSON)을 검색 결과 목록으로 변환 (테스트에서 직접 부름)
    List<RestaurantSearchResponseDTO> toRestaurantDTOs(String responseBody) throws JsonProcessingException {
        NaverApiResponseDTO naverResponse = objectMapper.readValue(responseBody, NaverApiResponseDTO.class);
        return naverResponse.getItems().stream()
                .map(this::convertToRestaurantDTO)
                .collect(Collectors.toList());
    }

    // 네이버 응답을 RestaurantSearchResponseDTO로 변환하는 메서드
    private RestaurantSearchResponseDTO convertToRestaurantDTO(NaverApiResponseDTO.Item item){
        return RestaurantSearchResponseDTO.builder()
                // 태그를 지운 뒤 HTML 문자(&amp; 등)를 한 번만 푼다 (#189)
                .title(HtmlTextUtil.unescapeOnce(HtmlTextUtil.removeTags(item.getTitle())))
                .category(FoodCategoryMapper.convertToFoodType(item.getCategory()))
                .address(HtmlTextUtil.unescapeOnce(item.getAddress()))
                .roadAddress(HtmlTextUtil.unescapeOnce(item.getRoadAddress()))
                .hashTags(FoodCategoryMapper.convertToHashTagList(item.getCategory()))
                .mapx(item.getMapx())
                .mapy(item.getMapy())
                .telephone(item.getTelephone())
                .build();
    }
}
