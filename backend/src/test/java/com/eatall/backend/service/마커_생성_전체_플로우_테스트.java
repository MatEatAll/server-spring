package com.eatall.backend.service;

import com.eatall.backend.web.dto.markerdto.MarkerRequestDTO;
import com.eatall.backend.web.dto.markerdto.MarkerResponseDTO;
import com.eatall.backend.web.dto.restaurantdto.RestaurantSearchResponseDTO;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
@Transactional
@Sql("/test-data.sql") // 테스트 데이터 로드
class 마커_생성_전체_플로우_테스트 {

    @Autowired
    private NaverSearchService naverSearchService;

    @Autowired
    private MarkerService markerService;

    @Test
    @Order(1)
    void 네이버_검색_API_테스트() {
        // given
        String query = "치킨집";
        // when
        List<RestaurantSearchResponseDTO> results = naverSearchService.searchRestaurants(query);
        // then
        assertThat(results).isNotEmpty(); // 결과를 잘 가져오는지 테스트
        System.out.println("검색 결과 수: " + results.size());

        RestaurantSearchResponseDTO first = results.get(0);
        System.out.println("첫 번째 결과: " + first.getTitle());
        System.out.println("카테고리: " + first.getCategory());
        System.out.println("주소: " + first.getRoadAddress());
    }

    @Test
    @Order(2)
    void 검색결과를_마커요청DTO로_변환_테스트() {
        // given
        List<RestaurantSearchResponseDTO> results = naverSearchService.searchRestaurants("치킨집");
        RestaurantSearchResponseDTO firstResult = results.get(0);

        // when: 사용자가 선택하면, markerRequestDTO로 변환
        MarkerRequestDTO.Create markerRequest = MarkerRequestDTO.Create.builder()
                .mapId(1L)
                .title(firstResult.getTitle())
                .category(firstResult.getCategory())
                .roadAddress(firstResult.getRoadAddress())
                .mapx(firstResult.getMapx())
                .mapy(firstResult.getMapy())
                .build();

        // then: 변환이 올바른지 검증
        assertThat(markerRequest.getTitle()).isEqualTo(firstResult.getTitle());
        assertThat(markerRequest.getMapx()).matches("\\d+"); // 숫자 문자열인지 확인

        System.out.println("변환된 DTO: ");
        System.out.println("제목 - " + firstResult.getTitle());
        System.out.println("X좌표 - " + firstResult.getMapx());
        System.out.println("Y좌표 - " + firstResult.getMapy());
        System.out.println("좌표 타입 - " + firstResult.getMapx().getClass());
    }

    @Test
    @Order(3)
    void 카테고리_변환_로직_테스트() {
        // given: 다양한 카테고리 검색
        String[] searchQueries = {"치킨집", "한식", "중식", "일식", "카페"};

        for (String query : searchQueries) {
            // when
            List<RestaurantSearchResponseDTO> results = naverSearchService.searchRestaurants(query);

            if (!results.isEmpty()) {
                RestaurantSearchResponseDTO first = results.get(0);
                System.out.println("=== 카테고리 변환 테스트 ===");
                System.out.println("검색어: " + query);
                System.out.println("네이버 카테고리: " + first.getCategory());

                // MarkerRequestDTO 생성하여 카테고리 변환 확인
                MarkerRequestDTO.Create request = MarkerRequestDTO.Create.builder()
                        .mapId(1L)
                        .title(first.getTitle())
                        .category(first.getCategory())
                        .roadAddress(first.getRoadAddress())
                        .mapx(first.getMapx())
                        .mapy(first.getMapy())
                        .build();

                System.out.println("변환할 카테고리: " + request.getCategory());
                System.out.println("---");
            }
        }
    }

    @Test
    @Order(4)
    @WithMockUser(username = "1") // 사용자 ID 1로 인증 모킹
    void 실제_마커_생성_테스트() {
        // given: 네이버 검색 결과
        List<RestaurantSearchResponseDTO> results = naverSearchService.searchRestaurants("치킨집");
        assertThat(results).isNotEmpty();

        RestaurantSearchResponseDTO selectedResult = results.get(0);

        // given: MarkerRequestDTO 생성
        MarkerRequestDTO.Create markerRequest = MarkerRequestDTO.Create.builder()
                .mapId(1L) // test-data.sql에서 생성한 지도 ID
                .title(selectedResult.getTitle())
                .category(selectedResult.getCategory())
                .roadAddress(selectedResult.getRoadAddress())
                .mapx(selectedResult.getMapx())
                .mapy(selectedResult.getMapy())
                .telephone(selectedResult.getTelephone())
                .address(selectedResult.getAddress())
                .build();

        // when: 실제 마커 생성
        MarkerResponseDTO.Create result = markerService.createMarker(markerRequest);

        // then: 생성 결과 검증
        System.out.println("=== 생성된 마커 정보 ===");
        System.out.println("마커 ID: " + result.getMarkerId());
        System.out.println("지도 ID: " + result.getMapId());
        System.out.println("마커 이름: " + result.getName());
        System.out.println("음식 카테고리: " + result.getFoodCategory());
        System.out.println("도로명주소: " + result.getRoadAddress());
        System.out.println("X좌표: " + result.getMapX());
        System.out.println("Y좌표: " + result.getMapY());
        System.out.println("생성자 ID: " + result.getCreateUserId());

        // 검증
        assertThat(result.getMarkerId()).isNotNull();
        assertThat(result.getMapId()).isEqualTo(1L);
        assertThat(result.getName()).isNotNull();
        assertThat(result.getFoodCategory()).isNotNull(); // 카테고리 변환 확인
        assertThat(result.getCreateUserId()).isEqualTo(1L);

        // 좌표 타입 변환 확인 (String → Integer → String)
        assertThat(result.getMapX()).isEqualTo(selectedResult.getMapx());
        assertThat(result.getMapY()).isEqualTo(selectedResult.getMapy());
    }

    @Test
    @Order(5)
    @WithMockUser(username = "1")
    void 중복_마커_생성_방지_테스트() {
        // given: 첫 번째 마커 생성
        List<RestaurantSearchResponseDTO> results = naverSearchService.searchRestaurants("치킨집");
        RestaurantSearchResponseDTO selected = results.get(0);

        MarkerRequestDTO.Create firstRequest = MarkerRequestDTO.Create.builder()
                .mapId(1L)
                .title(selected.getTitle())
                .category(selected.getCategory())
                .roadAddress(selected.getRoadAddress())
                .mapx(selected.getMapx())
                .mapy(selected.getMapy())
                .build();

        // 첫 번째 마커 생성
        MarkerResponseDTO.Create firstResult = markerService.createMarker(firstRequest);
        System.out.println("첫 번째 마커 생성 성공: " + firstResult.getMarkerId());

        // when & then: 같은 주소로 두 번째 마커 생성 시도
        MarkerRequestDTO.Create duplicateRequest = MarkerRequestDTO.Create.builder()
                .mapId(1L)
                .title("다른 이름의 치킨집")
                .category(selected.getCategory())
                .roadAddress(selected.getRoadAddress()) // 같은 주소!
                .mapx(selected.getMapx())
                .mapy(selected.getMapy())
                .build();

        try {
            markerService.createMarker(duplicateRequest);
            throw new AssertionError("중복 마커 생성이 허용되었습니다!");
        } catch (RuntimeException e) {
            System.out.println("중복 방지 성공: " + e.getMessage());
            assertThat(e.getMessage()).contains("이미 등록된 음식점입니다");
        }
    }

    @Test
    @Order(6)
    @WithMockUser(username = "1")
    void 전체_플로우_통합_테스트() {
        System.out.println("=== 🍗 검색부터 마커 생성까지 전체 플로우 테스트 ===");

        // 1단계: 네이버 검색
        System.out.println("1️⃣ 네이버에서 '피자' 검색 중...");
        List<RestaurantSearchResponseDTO> searchResults = naverSearchService.searchRestaurants("피자");
        assertThat(searchResults).isNotEmpty();
        System.out.println("✅ 검색 완료: " + searchResults.size() + "개 결과");

        // 2단계: 사용자가 결과 선택 (시뮬레이션)
        RestaurantSearchResponseDTO userChoice = searchResults.get(0);
        System.out.println("2️⃣ 사용자가 선택한 음식점: " + userChoice.getTitle());

        // 3단계: 프론트엔드에서 DTO 변환
        System.out.println("3️⃣ MarkerRequestDTO로 변환 중...");
        MarkerRequestDTO.Create request = MarkerRequestDTO.Create.builder()
                .mapId(1L)
                .title(userChoice.getTitle())
                .category(userChoice.getCategory())
                .roadAddress(userChoice.getRoadAddress())
                .mapx(userChoice.getMapx())
                .mapy(userChoice.getMapy())
                .telephone(userChoice.getTelephone())
                .build();
        System.out.println("✅ DTO 변환 완료");

        // 4단계: 백엔드에서 마커 생성
        System.out.println("4️⃣ 데이터베이스에 마커 저장 중...");
        MarkerResponseDTO.Create createdMarker = markerService.createMarker(request);
        System.out.println("✅ 마커 생성 완료!");

        // 5단계: 최종 결과 출력
        System.out.println("🎉 === 최종 생성된 마커 정보 ===");
        System.out.println("🆔 마커 ID: " + createdMarker.getMarkerId());
        System.out.println("🗺️ 지도 ID: " + createdMarker.getMapId());
        System.out.println("🏪 음식점 이름: " + createdMarker.getName());
        System.out.println("🍕 음식 카테고리: " + createdMarker.getFoodCategory());
        System.out.println("📍 주소: " + createdMarker.getRoadAddress());
        System.out.println("📌 좌표: (" + createdMarker.getMapX() + ", " + createdMarker.getMapY() + ")");
        System.out.println("👤 생성자: " + createdMarker.getCreateUserId());
        System.out.println("⏰ 생성시간: " + createdMarker.getCreatedAt());

        // 최종 검증
        assertThat(createdMarker.getMarkerId()).isNotNull();
        assertThat(createdMarker.getFoodCategory()).isNotNull();
        System.out.println("🎊 전체 플로우 테스트 성공!");
    }
}