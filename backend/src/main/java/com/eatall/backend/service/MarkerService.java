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
import com.eatall.backend.domain.dto.projection.MapWithParticipationDto;
import com.eatall.backend.domain.dto.projection.MarkerWithParticipationDto;
import com.eatall.backend.web.dto.markerdto.MarkerRequestDTO;
import com.eatall.backend.web.dto.markerdto.MarkerResponseDTO;
import com.eatall.backend.web.dto.restaurantdto.RestaurantSearchResponseDTO;
import com.eatall.backend.service.validator.MapValidator;
import com.eatall.backend.util.HtmlTextUtil;
import com.eatall.backend.util.MarkerNameMatcher;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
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
    private final FcmService fcmService;
    private final MapValidator mapValidator;

    public MarkerResponseDTO.Create createMarker(MarkerRequestDTO.Create requestDto){
        // 사용자 인증 및 권한 확인
        User user = getAuthenticatedUser();
        // 일반 사용자만 마커 생성 가능하도록 검증
        valdidateUserRoleForMarkerCreation(user);

        MapWithParticipationDto mapResult = getMapAndValidateParticipation(requestDto.getMapId(), user);
        Map map = mapResult.getMap();

        // 마커 등록 권한: 지도 권한 EDIT·ALL (READ는 MAP400-2, #190)
        mapValidator.validateMapWriteAuthority(mapResult.getParticipation());

        // 도로명 주소가 없는 장소는 지번 주소를 마커 주소로 사용 (#153)
        // 가게 이름·주소의 HTML 문자(&amp; 등)는 한 번만 풀어서 저장한다 (#189)
        String markerAddress = HtmlTextUtil.unescapeOnce(requestDto.getMarkerAddress());
        String markerName = HtmlTextUtil.unescapeOnce(requestDto.getTitle());

        // 중복 마커 체크: 같은 지도 + 같은 주소 + 맞춘 이름(띄어쓰기·대소문자·HTML 문자 무시)의 활성 마커가 있는지 (#196)
        validateDuplicateMarker(requestDto.getMapId(), markerAddress, markerName);

        Marker marker = Marker.builder()
                .map(map)
                .user(user)
                .name(markerName) // HTML 문자를 푼 음식점 이름 (#189)
                .foodCategory(requestDto.getCategory())
                .roadAddress(markerAddress)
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
                marker.getId(),
                FcmService.extraData("mapId", map.getId())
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
        User user = getAuthenticatedUser();
        getMapAndValidateParticipation(mapId, user);

        // NaverSearchService 위임
        return naverSearchService.searchRestaurants(query);
    }

    // 활성 마커 중복 체크 (주소만): 이름 없이 부르는 중복 체크 API용으로 남겨 둔다
    @Transactional(readOnly = true)
    public boolean isDuplicatedMarker(Long mapId, String roadAddress) {
        return markerRepository.existsActiveByMapIdAndRoadAddress(mapId, roadAddress);
    }

    // 활성 마커 중복 체크 (주소 + 이름, #196): 등록·되돌리기·이름을 받은 중복 체크 API가 같은 기준을 쓴다.
    // 주소는 DB에서 지금처럼 같은 값으로 거르고, 이름은 MarkerNameMatcher로 맞춰 비교한다.
    @Transactional(readOnly = true)
    public boolean isDuplicatedMarker(Long mapId, String roadAddress, String name) {
        List<String> activeNames = markerRepository.findActiveNamesByMapIdAndRoadAddress(mapId, roadAddress);
        if (activeNames.isEmpty()) {
            return false;
        }
        String key = MarkerNameMatcher.toMatchKey(name);
        return activeNames.stream().anyMatch(activeName -> MarkerNameMatcher.toMatchKey(activeName).equals(key));
    }

    // 마커 중복 체크 API용: 요청 주소를 마커 저장 때와 같은 방식으로 맞춘 뒤 검사
    // name이 없거나 비면 지금처럼 주소만 본다(구버전 앱 호환). 있으면 등록과 같은 기준(주소 + 맞춘 이름) (#196)
    @Transactional(readOnly = true)
    public boolean isDuplicatedMarkerAddress(Long mapId, String roadAddress, String name) {
        String normalized = roadAddress == null ? null : HtmlTextUtil.unescapeOnce(roadAddress.trim());
        if (name == null || name.isBlank()) {
            return isDuplicatedMarker(mapId, normalized);
        }
        return isDuplicatedMarker(mapId, normalized, name);
    }

    // 마커 중복 체크 API용 (이름 없음): 주소만 본다
    @Transactional(readOnly = true)
    public boolean isDuplicatedMarkerAddress(Long mapId, String roadAddress) {
        return isDuplicatedMarkerAddress(mapId, roadAddress, null);
    }

    // 지도별 활성 마커 목록 조회
    @Transactional(readOnly = true)
    public List<MarkerResponseDTO.Info> getMarkersByMap(Long mapId) {
        User user = getAuthenticatedUser();
        // 지도가 존재하는 지 및 참여 여부 확인
        getMapAndValidateParticipation(mapId, user);

        List<Marker> markers = markerRepository.findActiveByMapIdWithReviews(mapId);
        return MarkerConverter.toInfoDTOList(markers, blockedUserIdsOf(user));
    }

    // 활성 마커 상세 조회
    @Transactional(readOnly = true)
    public MarkerResponseDTO.Info getMarker(Long markerId) {
        User user = getAuthenticatedUser();
        MarkerWithParticipationDto markerResult = getMarkerAndValidateParticipation(markerId, user);
        return MarkerConverter.toInfoDTO(markerResult.getMarker(), blockedUserIdsOf(user));
    }

    // 활성 마커 삭제
    public MarkerResponseDTO.Delete deleteMarker(Long markerId) {
        User user = getAuthenticatedUser();
        MarkerWithParticipationDto markerResult = getMarkerWithParticipation(markerId, user.getId());
        Marker marker = markerResult.getMarker();
        MapParticipation participation = markerResult.getParticipation();

        // 삭제 권한: 지도의 관리자 (ALL)
        mapValidator.validateMapAuthority(participation, MapAuthority.ALL);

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
        User user = getAuthenticatedUser();
        // 지도 존재 여부 및 참여 여부 확인
        getMapAndValidateParticipation(mapId, user);

        // FoodType 반환
        FoodType foodType = FoodType.fromCode(foodCategoryCode);

        List<Marker> markers = markerRepository.findActiveByMapIdAndFoodCategory(mapId, foodType);

        return MarkerConverter.toInfoDTOList(markers, blockedUserIdsOf(user));
    }

    // 마커 복구
    public MarkerResponseDTO.Restore restoreMarker(Long markerId) {
        User user = getAuthenticatedUser();
        Marker marker = markerRepository.findById(markerId)
                .orElseThrow(() -> new MarkerExceptionHandler(ErrorStatus.MARKER_NOT_FOUND));

        MapWithParticipationDto mapResult = getMapWithParticipation(marker.getMap().getId(), user.getId());
        MapParticipation participation = mapResult.getParticipation();

        // 권한 확인 (관리자만 복구 가능)
        mapValidator.validateMapAuthority(participation, MapAuthority.ALL);

        // 삭제된 마커인지 확인
        if (!marker.getIsDeleted()) {
            throw new MarkerExceptionHandler(ErrorStatus.MARKER_NOT_DELETED);
        }

        // 30일 경과 확인
        if (marker.canPermanentlyDelete()) {
            throw new MarkerExceptionHandler(ErrorStatus.MARKER_RESTORE_PERIOD_EXPIRED);
        }

        // 복구 시점에 같은 주소 + 맞춘 이름의 활성 마커가 있는지 확인 (#196, 등록과 같은 기준)
        if (isDuplicatedMarker(marker.getMap().getId(), marker.getRoadAddress(), marker.getName())) {
            throw new MarkerExceptionHandler(ErrorStatus.MARKER_RESTORE_DUPLICATE_ADDRESS);
        }

        marker.restore();
        log.info("[MarkerService - restoreMarker] 마커 복구 완료 - ID: {}", markerId);

        return MarkerConverter.toRestoreDTO(marker);
    }

    // 삭제된 마커 목록 조회 (복구용): 내가 지금 ALL 권한을 가진 지도의 30일 이내 삭제 마커 (#185).
    // restoreMarker의 권한 확인(validateMapAuthority(participation, ALL))과 같은 조건이라, 목록에 있으면 권한상 복구할 수 있다.
    @Transactional(readOnly = true)
    public List<MarkerResponseDTO.DeletedInfo> getMyDeletedMarkers() {
        User user = getAuthenticatedUser();
        LocalDateTime thirtyDaysAgo = LocalDateTime.now().minusDays(30);

        List<Marker> deletedMarkers = markerRepository
                .findDeletedInMapsWithAuthorityWithinRetentionPeriod(user.getId(), MapAuthority.ALL, thirtyDaysAgo);

        if (deletedMarkers.isEmpty()) {
            return List.of();
        }

        // 지금 남아 있는 리뷰 수를 한 번에 집계 (항목마다 조회하지 않음)
        List<Long> markerIds = deletedMarkers.stream().map(Marker::getId).toList();
        java.util.Map<Long, Long> reviewCounts = markerRepository.countReviewsByMarkerIds(markerIds).stream()
                .collect(Collectors.toMap(
                        MarkerRepository.MarkerReviewCount::getMarkerId,
                        MarkerRepository.MarkerReviewCount::getReviewCount));

        return MarkerConverter.toDeletedInfoDTOList(deletedMarkers, reviewCounts);
    }

    // 인증된 사용자 조회
    // 조회자가 차단한 사용자 id (#204). 그 사람이 만든 마커의 createUserName을 가린다
    private java.util.Set<Long> blockedUserIdsOf(User viewer) {
        return new java.util.HashSet<>(userRepository.findBlockedUserIdsByBlockerId(viewer.getId()));
    }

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

    // 활성 마커 조회 및 참여 정보 조회
    private MarkerWithParticipationDto getMarkerWithParticipation(Long markerId, Long userId) {
        return markerRepository.findActiveByIdWithUserParticipation(markerId, userId)
                .orElseThrow(() -> new MarkerExceptionHandler(ErrorStatus.MARKER_NOT_FOUND));
    }

    // 지도 존재 여부 및 참여 정보 동시 조회
    private MapWithParticipationDto getMapWithParticipation(Long mapId, Long userId) {
        return mapRepository.findByIdWithUserParticipation(mapId, userId)
                .orElseThrow(() -> new MarkerExceptionHandler(ErrorStatus.MAP_NOT_EXISTS));
    }

    // 지도 조회 및 지도 참여 검증 (헬퍼)
    private MapWithParticipationDto getMapAndValidateParticipation(Long mapId, User user) {
        MapWithParticipationDto mapResult = getMapWithParticipation(mapId, user.getId());
        mapValidator.validateMapParticipation(mapResult.getParticipation());
        return mapResult;
    }

    // 활성 마커 조회 및 지도 참여 검증 (헬퍼)
    private MarkerWithParticipationDto getMarkerAndValidateParticipation(Long markerId, User user) {
        MarkerWithParticipationDto markerResult = getMarkerWithParticipation(markerId, user.getId());
        mapValidator.validateMapParticipation(markerResult.getParticipation());
        return markerResult;
    }

    // 중복 마커 검증 (같은 지도 + 같은 주소 + 맞춘 이름, #196)
    private void validateDuplicateMarker(Long mapId, String roadAddress, String name) {
        if (isDuplicatedMarker(mapId, roadAddress, name)) {
            throw new MarkerExceptionHandler(ErrorStatus.MARKER_DUPLICATE);
        }
    }
}
