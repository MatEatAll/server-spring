package com.eatall.backend.service;

import com.eatall.backend.apiPayload.code.status.ErrorStatus;
import com.eatall.backend.apiPayload.exception.handler.MapParticipationExceptionHandler;
import com.eatall.backend.apiPayload.exception.handler.MarkerExceptionHandler;
import com.eatall.backend.apiPayload.exception.handler.UserExceptionHandler;
import com.eatall.backend.config.auth.AuthenticationUtil;
import com.eatall.backend.converter.MarkerConverter;
import com.eatall.backend.domain.entity.Map;
import com.eatall.backend.domain.entity.Marker;
import com.eatall.backend.domain.entity.User;
import com.eatall.backend.domain.enums.FoodType;
import com.eatall.backend.domain.enums.MapAuthority;
import com.eatall.backend.domain.enums.NotificationType;
import com.eatall.backend.domain.enums.RoleType;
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

import java.time.LocalDateTime;
import java.util.List;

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
    private final FcmService fcmService;

    public MarkerResponseDTO.Create createMarker(MarkerRequestDTO.Create requestDto){
        // 사용자 인증 및 권한 확인
        User user = getAuthenticatedUser();
        Map map = getMapById(requestDto.getMapId());

        // 일반 사용자만 마커 생성 가능하도록 검증
        valdidateUserRoleForMarkerCreation(user);
        checkMarkerCreatePermission(user.getId(), requestDto.getMapId());

        // 중복 마커 체크 (같은 지도에 같은 주소의 마커가 있는지)
        validateDuplicateMarker(requestDto.getMapId(), requestDto.getRoadAddress());

        Marker marker = Marker.builder()
                .map(map)
                .user(user)
                .name(requestDto.getTitle()) // HTML 태그 제거한 음식점 이름
                .foodCategory(requestDto.getCategory())
                .roadAddress(requestDto.getRoadAddress())
                .isDeleted(false) // 첫 생성시 명시적으로 설정
                .mapX(requestDto.getMapx()) // Long 타입으로 저장
                .mapY(requestDto.getMapy()) // Long 타입으로 저장
                .build();

        markerRepository.save(marker);
        log.info("[MarkerService - createMarker] 마커 생성 완료 - ID: {}, 지도: {}", marker.getId(), map.getId());

        fcmService.sendToMapMembers(
                NotificationType.MARKER_CREATED,
                map.getId(),
                user.getId(),
                user.getNickname(),
                map.getTitle(),
                marker.getId()
        );

        return MarkerConverter.toCreateDTO(marker);
    }

    /**
     * 마커 생성 시 사용자 역할 검증
     * 일반 사용자(ROLE_USER)만 마커 생성 가능
     * @param user
     */
    private void valdidateUserRoleForMarkerCreation(User user) {
        if (user.getRoleName() != RoleType.ROLE_USER) {
            log.warn("[MarkerService - validateUserRoleForMarkerCreation] 마커 생성 권한 없음 - 사용자: {} ({})",
                    user.getNickname(), user.getRoleName());
            throw new MarkerExceptionHandler(ErrorStatus.MARKER_CREATE_FORBIDDEN);
        }
    }

    // 특정 지도에서 음식점 검색 권한 확인 후 NaverSearchService 위임
    @Transactional(readOnly = true)
    public List<RestaurantSearchResponseDTO> searchRestaurantsForMap(Long mapId, String query) {
        // 지도 존재 및 접근 권한 확인
        validateMapAccess(mapId);

        // NaverSearchService 위임
        return naverSearchService.searchRestaurants(query);
    }

    // 활성 마커 중복 체크
    @Transactional(readOnly = true)
    public boolean isDuplicatedMarker(Long mapId, String roadAddress) {
        return markerRepository.existsActiveByMapIdAndRoadAddress(mapId, roadAddress);
    }

    // 지도별 활성 마커 목록 조회
    @Transactional(readOnly = true)
    public List<MarkerResponseDTO.Info> getMarkersByMap(Long mapId) {
        // 지도가 존재하는 지 확인
        getMapById(mapId);

        List<Marker> markers = markerRepository.findActiveByMapIdWithReviews(mapId);
        return MarkerConverter.toInfoDTOList(markers);
    }

    // 활성 마커 상세 조회
    @Transactional(readOnly = true)
    public MarkerResponseDTO.Info getMarker(Long markerId) {
        Marker marker = getMarkerById(markerId);
        return MarkerConverter.toInfoDTO(marker);
    }

    // 활성 마커 삭제
    public MarkerResponseDTO.Delete deleteMarker(Long markerId) {
        User user = getAuthenticatedUser();
        Marker marker = markerRepository.findActiveByIdAndUserId(markerId, user.getId())
                .orElseThrow(() -> new MarkerExceptionHandler(ErrorStatus.MARKER_DELETE_PERMISSION_DENIED));

        // 이미 삭제된 마커인지 확인
        if (marker.getIsDeleted()) {
            throw new MarkerExceptionHandler(ErrorStatus.MARKER_ALREADY_DELETED);
        }

        long reviewCount = markerRepository.countReviewsByMarkerId(markerId);

        if (reviewCount > 0) {
            // 리뷰가 있는 경우: 소프트 삭제
            marker.softDelete();
            log.info("[MarkerService - deleteMarker] 마커 소프트 삭제 - ID: {}, 보존된 리뷰 수: {}",
                    markerId, reviewCount);

            return MarkerConverter.toSoftDeleteDTO(marker, reviewCount);

        } else {
            // 리뷰가 없는 경우: 하드 삭제
            Long markerIdForResponse = marker.getId();
            markerRepository.delete(marker);
            log.info("[MarkerService - deleteMarker] 마커 하드 삭제 - ID: {}", markerId);

            return MarkerConverter.toHardDeleteDTO(markerIdForResponse);
        }
    }

    // 내 활성 마커 목록 조회
    @Transactional(readOnly = true)
    public List<MarkerResponseDTO.Info> getMyMarkers() {
        User user = getAuthenticatedUser();
        List<Marker> markers = markerRepository.findActiveByUserId(user.getId());
        return MarkerConverter.toInfoDTOList(markers);
    }

    // 카테고리별 활성 마커 조회
    @Transactional(readOnly = true)
    public List<MarkerResponseDTO.Info> getMarkersByCategory(Long mapId, Integer foodCategoryCode) {
        // 지도 존재 확인
        getMapById(mapId);

        // FoodType 반환
        FoodType foodType = FoodType.fromCode(foodCategoryCode);

        List<Marker> markers = markerRepository.findActiveByMapIdAndFoodCategory(mapId, foodType);

        return MarkerConverter.toInfoDTOList(markers);
    }

    // 마커 복구
    public MarkerResponseDTO.Restore restoreMarker(Long markerId) {
        User user = getAuthenticatedUser();
        Marker marker = markerRepository.findById(markerId)
                .orElseThrow(() -> new MarkerExceptionHandler(ErrorStatus.MARKER_NOT_FOUND));

        // 권한 확인
        if (!marker.getUser().getId().equals(user.getId())) {
            throw new MarkerExceptionHandler(ErrorStatus.MARKER_RESTORE_PERMISSION_DENIED);
        }

        // 삭제된 마커인지 확인
        if (!marker.getIsDeleted()) {
            throw new MarkerExceptionHandler(ErrorStatus.MARKER_NOT_DELETED);
        }

        // 30일 경과 확인
        if (marker.canPermanentlyDelete()) {
            throw new MarkerExceptionHandler(ErrorStatus.MARKER_RESTORE_PERIOD_EXPIRED);
        }

        // 복구 시점에 같은 도로명 주소에 활성 마커가 있는지 확인
        if (isDuplicatedMarker(marker.getMap().getId(), marker.getRoadAddress())) {
            throw new MarkerExceptionHandler(ErrorStatus.MARKER_RESTORE_DUPLICATE_ADDRESS);
        }

        marker.restore();
        log.info("[MarkerService - restoreMarker] 마커 복구 완료 - ID: {}", markerId);

        return MarkerConverter.toRestoreDTO(marker);
    }

    // 삭제된 마커 목록 조회 (복구용)
    @Transactional(readOnly = true)
    public List<MarkerResponseDTO.DeletedInfo> getMyDeletedMarkers() {
        User user = getAuthenticatedUser();
        LocalDateTime thirtyDaysAgo = LocalDateTime.now().minusDays(30);

        List<Marker> deletedMarkers = markerRepository
                .findDeletedByUserIdWithinRetentionPeriod(user.getId(), thirtyDaysAgo);

        return MarkerConverter.toDeletedInfoDTOList(deletedMarkers);
    }

    // 마커 생성 권한 체크
    private void checkMarkerCreatePermission(Long userId, Long mapId) {
        MapParticipation participation = mapParticipationRepository.findByMapIdAndUserId(mapId, userId)
                .orElseThrow(() -> new MapParticipationExceptionHandler(ErrorStatus.MAP_PARTICIPATION_NOT_FOUND));

        if (participation.getAuthority() != MapAuthority.ALL) {
            throw new MarkerExceptionHandler(ErrorStatus.MARKER_PERMISSION_DENIED);
        }
    }

    // 인증된 사용자 조회
    private User getAuthenticatedUser() {
        Long userId = AuthenticationUtil.getAuthenticatedUserId();
        return userRepository.findById(userId)
                .orElseThrow(
                        () -> new UserExceptionHandler(ErrorStatus.USER_NOT_EXISTS));
    }

    // 지도 존재 여부 조회
    private Map getMapById(Long mapId) {
        return mapRepository.findById(mapId)
                .orElseThrow(() -> new MarkerExceptionHandler(ErrorStatus.MAP_NOT_EXISTS));
    }

    // 활성 마커 조회
    private Marker getMarkerById(Long markerId) {
        return markerRepository.findActiveById(markerId)
                .orElseThrow(() -> new MarkerExceptionHandler(ErrorStatus.MARKER_NOT_FOUND));
    }

    // 지도 접근 권한 검증
    private void validateMapAccess(Long mapId) {
        User user = getAuthenticatedUser();
        getMapById(mapId);

        mapParticipationRepository.findByMapIdAndUserId(mapId, user.getId())
                .orElseThrow(() -> new MarkerExceptionHandler(ErrorStatus.MAP_ACCESS_DENIED));
    }

    // 중복 마커 검증
    private void validateDuplicateMarker(Long mapId, String roadAddress) {
        if (isDuplicatedMarker(mapId, roadAddress)) {
            throw new MarkerExceptionHandler(ErrorStatus.MARKER_DUPLICATE);
        }
    }
}
