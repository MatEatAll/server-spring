package com.eatall.backend.web.controller;

import com.eatall.backend.apiPayload.ApiResponse;
import com.eatall.backend.service.MarkerService;
import com.eatall.backend.service.NaverSearchService;
import com.eatall.backend.web.dto.restaurantdto.RestaurantSearchResponseDTO;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.*;
import com.eatall.backend.web.dto.markerdto.MarkerRequestDTO;
import com.eatall.backend.web.dto.markerdto.MarkerResponseDTO;

import java.util.List;

@Slf4j
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/markers")
@Tag(name = "Marker", description = "마커 관련 API + 네이버 지역검색 API (/api/markers/search)")
public class MarkerController {
    private final MarkerService markerService;
    private final NaverSearchService naverSearchService;

    @Operation(summary = "음식점 검색", description = "음식점 검색. 네이버 지역 검색 api 테스트용입니다.")
    @GetMapping("/search")
    public ApiResponse<List<RestaurantSearchResponseDTO>> searchRestaurants(
            @Parameter(description = "검색할 음식점 이름 또는 키워드", example = "버거도프")
            @RequestParam String query) {

        log.info("[MarkerController - searchRestaurants] - 음식점 검색 요청 - 검색어: {}", query);
        List<RestaurantSearchResponseDTO> searchResults = naverSearchService.searchRestaurants(query);

        log.info("[MarkerController - searchRestaurants] - 음식점 검색 완료 - 검색어: {}, 결과 개수: {}",
                query, searchResults.size());
        return ApiResponse.onSuccess(searchResults);
    }

    @Operation(summary = "지도별 음식점 검색", description = "특정 지도에서 네이버 API를 통해 음식점을 검색합니다.")
    @GetMapping("/map/{mapId}/search")
    public ApiResponse<List<RestaurantSearchResponseDTO>> searchRestaurantsForMap(
            @Parameter(description = "지도 ID") @PathVariable Long mapId,
            @Parameter(description = "검색어") @RequestParam String query) {
        log.info("[MarkerController - searchRestaurantsForMap] - 지도 ID {} 에서 '{}' 검색", mapId, query);
        List<RestaurantSearchResponseDTO> response = markerService.searchRestaurantsForMap(mapId, query);
        return ApiResponse.onSuccess(response);
    }

    @Operation(summary = "마커 생성", description = "음식점 검색 결과를 바탕으로 특정 지도에 새로운 마커를 생성합니다. "
            + "그 지도의 권한이 EDIT·ALL인 멤버만 등록할 수 있고, READ 멤버는 MAP400-2를 받습니다. "
            + "같은 지도에 같은 주소이면서 이름이 같은 활성 마커가 있으면 MARKER400-2입니다. "
            + "이름은 띄어쓰기·대소문자·HTML 문자(&amp; 등)를 무시하고 비교하며, 같은 주소라도 이름이 다르면 등록됩니다.")
    @PostMapping
    public ApiResponse<MarkerResponseDTO.Create> createMarker(
            @Valid @RequestBody MarkerRequestDTO.Create request) {
        log.info("[MarkerController - createMarker] - 마커 생성 요청: {}", request);
        MarkerResponseDTO.Create response = markerService.createMarker(request);
        return ApiResponse.onSuccess(response);
    }

    @Operation(summary = "마커 중복 체크", description = "같은 지도에 같은 주소의 활성 마커가 이미 있는지 확인합니다. "
            + "name(가게 이름, 선택)을 함께 보내면 마커 등록과 같은 기준(같은 주소 + 띄어쓰기·대소문자·HTML 문자를 무시한 같은 이름)으로 확인합니다. "
            + "name이 없거나 비어 있으면 이전처럼 주소만 확인하므로, true여도 이름이 다르면 실제 등록은 성공할 수 있습니다.")
    @GetMapping("/map/{mapId}/duplicate-check")
    public ApiResponse<Boolean> checkDuplicate(
            @Parameter(description = "지도 ID") @PathVariable Long mapId,
            @Parameter(description = "도로명 주소") @RequestParam String roadAddress,
            @Parameter(description = "가게 이름 (선택, 마커 등록 요청의 title과 같은 값)", example = "스타벅스 롯데백화점점")
            @RequestParam(required = false) String name) {

        log.info("[MarkerController - checkDuplicate] - 지도 ID {} 에서 주소 '{}' 이름 '{}' 중복 체크", mapId, roadAddress, name);
        boolean isDuplicate = markerService.isDuplicatedMarkerAddress(mapId, roadAddress, name);
        return ApiResponse.onSuccess(isDuplicate);
    }

    @Operation(summary = "지도별 마커 목록 조회", description = "특정 지도의 모든 활성 마커를 조회합니다. "
            + "내가 차단한 사람이 만든 마커는 createUserName이 '차단한 사용자'입니다(createUserId·reviewCount는 그대로, #204).")
    @GetMapping("/map/{mapId}")
    public ApiResponse<List<MarkerResponseDTO.Info>> getMarkersByMap(
            @Parameter(description = "지도 ID") @PathVariable Long mapId) {

        log.info("[MarkerController - getMarkersByMap] - 지도 ID {}의 마커 목록 조회", mapId);
        List<MarkerResponseDTO.Info> response = markerService.getMarkersByMap(mapId);
        return ApiResponse.onSuccess(response);
    }

    @Operation(summary = "마커 상세 조회", description = "특정 활성 마커의 상세 정보를 조회합니다. "
            + "내가 차단한 사람이 만든 마커는 createUserName이 '차단한 사용자'입니다(createUserId·reviewCount는 그대로, #204).")
    @GetMapping("/{markerId}")
    public ApiResponse<MarkerResponseDTO.Info> getMarker(
            @Parameter(description = "마커 ID") @PathVariable Long markerId) {

        log.info("[MarkerController - getMarker] - 마커 ID {}의 상세 정보 조회", markerId);
        MarkerResponseDTO.Info response = markerService.getMarker(markerId);
        return ApiResponse.onSuccess(response);
    }

    @Operation(summary = "사용자별 마커 조회", description = "현재 로그인한 사용자가 생성한 모든 활성 마커를 조회합니다.")
    @GetMapping("/my")
    public ApiResponse<List<MarkerResponseDTO.Info>> getMyMarkers() {

        log.info("[MarkerController - getMyMarkers] - 내 마커 목록 조회");
        List<MarkerResponseDTO.Info> response = markerService.getMyMarkers();
        return ApiResponse.onSuccess(response);
    }

    @Operation(summary = "지도별 음식 카테고리 마커 조회", description = "특정 지도에서 특정 음식 카테고리의 활성 마커들을 조회합니다. "
            + "내가 차단한 사람이 만든 마커는 createUserName이 '차단한 사용자'입니다(createUserId·reviewCount는 그대로, #204).")
    @GetMapping("/map/{mapId}/category/{foodCategoryCode}")
    public ApiResponse<List<MarkerResponseDTO.Info>> getMarkersByCategory(
            @Parameter(description = "지도 ID") @PathVariable Long mapId,
            @Parameter(description = "음식 카테고리 (1: KOREAN 등)") @PathVariable Integer foodCategoryCode){

        log.info("[MarkerController - getMarkersByCategory] - 지도 ID {}의 {} 카테고리 마커 조회", mapId, foodCategoryCode);
        List<MarkerResponseDTO.Info> response = markerService.getMarkersByCategory(mapId, foodCategoryCode);
        return ApiResponse.onSuccess(response);
    }

    @Operation(summary = "마커 삭제", description = "특정 활성 마커를 삭제합니다. 리뷰가 있는 경우 30일간 복구 가능한 소프트 삭제됩니다.")
    @DeleteMapping("/{markerId}")
    public ApiResponse<MarkerResponseDTO.Delete> deleteMarker(@PathVariable Long markerId) {
        log.info("[MarkerController - deleteMarker] - 마커 ID {}의 삭제 요청", markerId);
        MarkerResponseDTO.Delete response = markerService.deleteMarker(markerId);
        return ApiResponse.onSuccess(response);
    }

    @Operation(summary = "마커 복구", description = "삭제된 마커를 복구합니다. 삭제 후 30일 내에만 가능합니다. "
            + "그 지도에서 ALL 권한을 가진 참여자만 복구할 수 있습니다(등록자·삭제자 여부와 무관, 권한 부족 MAP400-2, 비참여 MAP403-1). "
            + "같은 지도의 같은 주소에 이름이 같은(띄어쓰기·대소문자·HTML 문자 무시) 활성 마커가 있으면 MARKER400-5.")
    @PostMapping("/{markerId}/restore")
    public ApiResponse<MarkerResponseDTO.Restore> restoreMarker(@PathVariable Long markerId) {
        log.info("[MarkerController - restoreMarker] - 마커 ID {}의 복구 요청", markerId);
        MarkerResponseDTO.Restore response = markerService.restoreMarker(markerId);
        return ApiResponse.onSuccess(response);
    }

    @Operation(summary = "삭제된 마커 목록", description = "내가 지금 ALL 권한을 가진 지도의 마커 중 삭제 후 30일이 지나지 않은 마커 목록을 조회합니다. "
            + "누가 등록했는지·누가 지웠는지와 관계없이, 복구 권한(그 지도의 ALL 권한)과 같은 기준입니다. "
            + "그래서 ALL이 아닌 등록자(READ·EDIT)나 강퇴된 사람의 목록에는 나오지 않습니다. 리뷰가 없는 마커는 삭제 즉시 완전히 지워져 목록에 나오지 않습니다. "
            + "항목마다 지도 ID·이름(mapId, mapTitle)과 지금 남아 있는 리뷰 수(reviewCount), "
            + "음식 종류(foodCategory, 지도 마커 목록과 같은 값·형식, 없으면 null)를 주고, deletionReason은 항상 null입니다. "
            + "순서는 정해져 있지 않습니다.")
    @GetMapping("/deleted")
    public ApiResponse<List<MarkerResponseDTO.DeletedInfo>> getMyDeletedMarkers() {
        log.info("[MarkerController - getMyDeletedMarkers] - 삭제된 마커 목록 조회");
        List<MarkerResponseDTO.DeletedInfo> response = markerService.getMyDeletedMarkers();
        return ApiResponse.onSuccess(response);
    }

}
