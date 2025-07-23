package com.eatall.backend.service;

import com.eatall.backend.apiPayload.code.status.ErrorStatus;
import com.eatall.backend.apiPayload.exception.handler.MarkerExceptionHandler;
import com.eatall.backend.apiPayload.exception.handler.UserExceptionHandler;
import com.eatall.backend.config.auth.AuthenticationUtil;
import com.eatall.backend.domain.entity.Map;
import com.eatall.backend.domain.entity.Marker;
import com.eatall.backend.domain.entity.User;
import com.eatall.backend.domain.enums.FoodType;
import com.eatall.backend.domain.enums.MapAuthority;
import com.eatall.backend.domain.mapping.MapParticipation;
import com.eatall.backend.repository.MapParticipationRepository;
import com.eatall.backend.repository.MapRepository;
import com.eatall.backend.repository.MarkerRepository;
import com.eatall.backend.repository.UserRepository;
import com.eatall.backend.web.dto.markerdto.MarkerRequestDTO;
import com.eatall.backend.web.dto.markerdto.MarkerResponseDTO;
import com.eatall.backend.web.dto.restaurantdto.RestaurantSearchResponseDTO;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
@Transactional
public class MarkerService {
    private final UserRepository userRepository;
    private final MapRepository mapRepository;
    private final MarkerRepository markerRepository;
    private final MapParticipationRepository mapParticipationRepository;
    private final NaverSearchService naverSearchService;

    public MarkerResponseDTO.Create createMarker(MarkerRequestDTO.Create requestDto){
        Long userId = AuthenticationUtil.getAuthenticatedUserId();
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new UserExceptionHandler(ErrorStatus.USER_NOT_EXISTS));
        Map map = mapRepository.findById(requestDto.getMapId())
                .orElseThrow(() -> new MarkerExceptionHandler(ErrorStatus.MAP_NOT_FOUND));

        // 마커 생성 권한 체크
        checkMarkerCreatePermission(userId, requestDto.getMapId());

        // 중복 마커 체크 (같은 지도에 같은 주소의 마커가 있는지)
        if (isDuplicatedMarker(requestDto.getMapId(), requestDto.getRoadAddress())) {
            throw new MarkerExceptionHandler(ErrorStatus.MARKER_DUPLICATE);
        }

        // 네이버 카테고리를 FoodType으로 변환
        FoodType foodType = convertNaverCategoryToFoodType(requestDto.getCategory());

        Marker marker = Marker.builder()
                .map(map)
                .user(user)
                .name(requestDto.getTitle()) // HTML 태그 제거한 음식점 이름
                .foodCategory(foodType)
                .roadAddress(requestDto.getRoadAddress())
                .mapX(Long.valueOf(requestDto.getMapx())) // Long 타입으로 저장
                .mapY(Long.valueOf(requestDto.getMapy())) // Long 타입으로 저장
                .build();

        markerRepository.save(marker);

        return MarkerResponseDTO.Create.builder()
                .markerId(marker.getId())
                .mapId(map.getId())
                .name(marker.getName())
                .foodCategory(marker.getFoodCategory())
                .roadAddress(marker.getRoadAddress())
                .mapX(marker.getMapX())
                .mapY(marker.getMapY())
                .createUserId(user.getId())
                .createdAt(marker.getCreatedAt())
                .build();
    }

    // 특정 지도에서 음식점 검색 권한 확인 후 NaverSearchService 위임
    @Transactional(readOnly = true)
    public List<RestaurantSearchResponseDTO> searchRestaurantsForMap(Long mapId, String query) {
        // 지도 존재 확인
        Map map = mapRepository.findById(mapId)
                .orElseThrow(() -> new MarkerExceptionHandler(ErrorStatus.MAP_NOT_FOUND));

        // 지도 접근 권한 확인
        Long userId = AuthenticationUtil.getAuthenticatedUserId();
        mapParticipationRepository.findByMapIdAndUserId(userId, mapId)
                .orElseThrow(() -> new MarkerExceptionHandler(ErrorStatus.MAP_ACCESS_DENIED));

        return naverSearchService.searchRestaurants(query);
    }

    // 중복 마커 검증 메서드
    @Transactional(readOnly = true)
    public boolean isDuplicatedMarker(Long mapId, String roadAddress) {
        return markerRepository.existsByMapIdAndRoadAddress(mapId, roadAddress);
    }

    private FoodType convertNaverCategoryToFoodType(String naverCategory) {
        if (naverCategory == null) return FoodType.ETC;

        String category = naverCategory.toLowerCase();

        if (category.contains("한식") || category.contains("korean")) {
            return FoodType.KOREAN;
        } else if (category.contains("중식") || category.contains("chinese")) {
            return FoodType.CHINESE;
        } else if (category.contains("일식") || category.contains("japanese")) {
            return FoodType.JAPANESE;
        } else if (category.contains("양식") || category.contains("western")) {
            return FoodType.WESTERN;
        } else if (category.contains("치킨") || category.contains("chicken") ||
                category.contains("햄버거") || category.contains("burger") ||
                category.contains("피자") || category.contains("pizza") ||
                category.contains("패스트푸드") || category.contains("fast")) {
            return FoodType.FAST_FOOD;
        } else if (category.contains("분식") || category.contains("김밥") || category.contains("떡볶이") ||
                category.contains("순대") || category.contains("튀김") || category.contains("어묵")) {
            return FoodType.BUNSIK;
        } else if (category.contains("구이") || category.contains("삼겹살") || category.contains("갈비") ||
                category.contains("bbq") || category.contains("고기") || category.contains("바베큐")) {
            return FoodType.BBQ;
        } else if (category.contains("회") || category.contains("해산물") || category.contains("초밥") ||
                category.contains("스시") || category.contains("수산물") || category.contains("생선")) {
            return FoodType.SEAFOOD;
        } else if (category.contains("퓨전") || category.contains("fusion") ||
                category.contains("아시안") || category.contains("이탈리안") ||
                category.contains("멕시칸") || category.contains("태국")) {
            return FoodType.FUSION;
        } else if (category.contains("카페") || category.contains("cafe") || category.contains("dessert") ||
                category.contains("coffee") || category.contains("커피")) {
            return FoodType.CAFE;
        } else if (category.contains("빵") || category.contains("베이커리") ||
                category.contains("bakery") || category.contains("제과")) {
            return FoodType.BAKERY;
        } else {
            return FoodType.ETC;
        }
    }

    @Transactional(readOnly = true)
    public List<MarkerResponseDTO.Info> getMarkersByMap(Long mapId) {
        // 지도가 존재하는지 확인
        Map map = mapRepository.findById(mapId)
                .orElseThrow(() -> new MarkerExceptionHandler(ErrorStatus.MAP_NOT_FOUND));

        List<Marker> markers = markerRepository.findByMapId(mapId);

        return markers.stream()
                .map(this::convertToInfoDTO)
                .collect(Collectors.toList());
    }

    @Transactional(readOnly = true)
    public MarkerResponseDTO.Info getMarker(Long markerId) {
        Marker marker = markerRepository.findById(markerId)
                .orElseThrow(() -> new MarkerExceptionHandler(ErrorStatus.MARKER_NOT_FOUND));

        return convertToInfoDTO(marker);
    }

    public void deleteMarker(Long markerId) {
        Long userId = AuthenticationUtil.getAuthenticatedUserId();

        // 마커 존재 및 소유권 확인
        Marker marker = markerRepository.findByIdAndUserId(markerId, userId)
                .orElseThrow(() -> new MarkerExceptionHandler(ErrorStatus.MARKER_DELETE_PERMISSION_DENIED));

        markerRepository.delete(marker);
    }

    @Transactional(readOnly = true)
    public List<MarkerResponseDTO.Info> getMyMarkers() {
        Long userId = AuthenticationUtil.getAuthenticatedUserId();
        List<Marker> markers = markerRepository.findByUserId(userId);

        return markers.stream()
                .map(this::convertToInfoDTO)
                .collect(Collectors.toList());
    }

    @Transactional(readOnly = true)
    public List<MarkerResponseDTO.Info> getMarkersByCategory(Long mapId, Integer foodCategoryCode) {
        // 지도 존재 확인
        Map map = mapRepository.findById(mapId)
                .orElseThrow(() -> new MarkerExceptionHandler(ErrorStatus.MAP_NOT_FOUND));

        // FoodType 반환
        FoodType foodType = FoodType.fromCode(foodCategoryCode);

        List<Marker> markers = markerRepository.findByMapIdAndFoodCategory(mapId, foodType);

        return markers.stream()
                .map(this::convertToInfoDTO)
                .collect(Collectors.toList());
    }

    // 마커 생성 권한 체크
    private void checkMarkerCreatePermission(Long userId, Long mapId) {
        MapParticipation participation = mapParticipationRepository.findByMapIdAndUserId(userId, mapId)
                .orElseThrow(() -> new MarkerExceptionHandler(ErrorStatus.MAP_PARTICIPATION_NOT_FOUND));

        // 권한 체크: 지도에 참여한 유저들은 각자의 마커를 생성 가능
        if (participation.getAuthority() != MapAuthority.ALL) {
            throw new MarkerExceptionHandler(ErrorStatus.MARKER_PERMISSION_DENIED);
        }
    }

    // Marker -> MarkerResponseDTO.Info 변환
    private MarkerResponseDTO.Info convertToInfoDTO(Marker marker) {
        return MarkerResponseDTO.Info.builder()
                .markerId(marker.getId())
                .mapId(marker.getMap().getId())
                .mapTitle(marker.getMap().getTitle())
                .name(marker.getName())
                .foodCategory(marker.getFoodCategory())
                .roadAddress(marker.getRoadAddress())
                .mapX(marker.getMapX())
                .mapY(marker.getMapY())
                .createUserId(marker.getUser().getId())
                .createUserName(marker.getUser().getNickname())
                .createdAt(marker.getCreatedAt())
                .updatedAt(marker.getUpdatedAt())
                .build();
    }
}
