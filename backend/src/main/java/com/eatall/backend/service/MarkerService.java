package com.eatall.backend.service;

import com.eatall.backend.apiPayload.code.status.ErrorStatus;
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
import jakarta.persistence.EntityNotFoundException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class MarkerService {
    private final UserRepository userRepository;
    private final MapRepository mapRepository;
    private final MarkerRepository markerRepository;
    private final MapParticipationRepository mapParticipationRepository;

    @Transactional
    public MarkerResponseDTO.Create createMarker(MarkerRequestDTO.Create requestDto){
        Long userId = AuthenticationUtil.getAuthenticatedUserId();
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new UserExceptionHandler(ErrorStatus.USER_NOT_EXISTS));
        Map map = mapRepository.findById(requestDto.getMapId())
                .orElseThrow(() -> new RuntimeException("지도를 찾을 수 없습니다."));

        // 마커 생성 권한 체크
        checkMarkerCreatePermission(userId, requestDto.getMapId());

        Marker marker = Marker.builder()
                .map(map)
                .user(user)
                .name(requestDto.getName()) // 음식점 이름
                .food_category(requestDto.getFoodCategory())
                .road_address(requestDto.getRoadAddress())
                .map_x(requestDto.getMapX())
                .map_y(requestDto.getMapY())
                .build();

        markerRepository.save(marker);

        return MarkerResponseDTO.Create.builder()
                .markerId(marker.getId())
                .mapId(map.getId())
                .name(marker.getName())
                .foodCategory(marker.getFood_category())
                .roadAddress(marker.getRoad_address())
                .mapX(marker.getMap_x())
                .mapY(marker.getMap_y())
                .createUserId(user.getId())
                .createdAt(marker.getCreatedAt())
                .build();
    }

    @Transactional(readOnly = true)
    public List<MarkerResponseDTO.Info> getMarkersByMap(Long mapId) {
        // 지도가 존재하는지 확인
        Map map = mapRepository.findById(mapId)
                .orElseThrow(() -> new RuntimeException("지도를 찾을 수 없습니다."));

        List<Marker> markers = markerRepository.findByMapId(mapId);

        return markers.stream()
                .map(this::convertToInfoDTO)
                .collect(Collectors.toList());
    }

    @Transactional(readOnly = true)
    public MarkerResponseDTO.Info getMarker(Long markerId) {
        Marker marker = markerRepository.findById(markerId)
                .orElseThrow(() -> new RuntimeException("마커를 찾을 수 없습니다."));

        return convertToInfoDTO(marker);
    }

    @Transactional
    public void deleteMarker(Long markerId) {
        Long userId = AuthenticationUtil.getAuthenticatedUserId();

        // 마커 존재 및 소유권 확인
        Marker marker = markerRepository.findByIdAndUserId(markerId, userId)
                .orElseThrow(() -> new RuntimeException("마커를 찾을 수 없거나 삭제 권한이 없습니다."));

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
                .orElseThrow(() -> new RuntimeException("지도를 찾을 수 없습니다."));

        // FoodType 반환
        FoodType foodType = FoodType.fromCode(foodCategoryCode);

        List<Marker> markers = markerRepository.findByMapIdAndFoodCategory(mapId, foodType);

        return markers.stream()
                .map(this::convertToInfoDTO)
                .collect(Collectors.toList());
    }

    // 마커 생성 권한 체크
    private void checkMarkerCreatePermission(Long userId, Long mapId) {
        MapParticipation participation = mapParticipationRepository.findByUserIdAndMapId(userId, mapId)
                .orElseThrow(() -> new RuntimeException("해당 지도에 참여하지 않았습니다."));

        // 권한 체크: 지도에 참여한 유저들은 각자의 마커를 생성 가능
        if (participation.getAuthority() != MapAuthority.ALL) {
            throw new RuntimeException("마커 생성 권한이 없습니다.");
        }
    }

    // Marker -> MarkerResponseDTO.Info 변환
    private MarkerResponseDTO.Info convertToInfoDTO(Marker marker) {
        return MarkerResponseDTO.Info.builder()
                .markerid(marker.getId())
                .mapId(marker.getMap().getId())
                .mapTitle(marker.getMap().getTitle())
                .name(marker.getName())
                .foodCategory(marker.getFood_category())
                .roadAddress(marker.getRoad_address())
                .mapX(marker.getMap_x())
                .mapY(marker.getMap_y())
                .createUserId(marker.getUser().getId())
                .createUserName(marker.getUser().getNickname())
                .createdAt(marker.getCreatedAt())
                .updatedAt(marker.getUpdatedAt())
                .build();
    }

}
