package com.eatall.backend.service;

import com.eatall.backend.apiPayload.code.status.ErrorStatus;
import com.eatall.backend.apiPayload.exception.handler.MapExceptionHandler;
import com.eatall.backend.apiPayload.exception.handler.UserExceptionHandler;
import com.eatall.backend.config.auth.AuthenticationUtil;
import com.eatall.backend.domain.entity.Map;
import com.eatall.backend.domain.entity.User;
import com.eatall.backend.domain.enums.MapAuthority;
import com.eatall.backend.domain.enums.MapRole;
import com.eatall.backend.domain.mapping.MapParticipation;
import com.eatall.backend.repository.MapParticipationRepository;
import com.eatall.backend.repository.MapRepository;
import com.eatall.backend.repository.UserRepository;
import com.eatall.backend.web.dto.mapdto.MapRequestDTO;
import com.eatall.backend.web.dto.mapdto.MapResponseDTO;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Slf4j
@Service
@RequiredArgsConstructor
public class MapService {
    private final UserRepository userRepository;
    private final MapRepository mapRepository;
    private final MapParticipationRepository mapParticipationRepository;

    @Transactional
    public MapResponseDTO.Create createMap(MapRequestDTO.Create requestDto){
        Long userId = AuthenticationUtil.getAuthenticatedUserId();
        log.debug("Security Context에 저장되어있는 userId는 {}입니다.", userId);

        User user = userRepository.findById(userId)
                .orElseThrow(() -> new UserExceptionHandler(ErrorStatus.USER_NOT_EXISTS));

        Map map = Map.builder()
                .title(requestDto.getTitle())
                .description(requestDto.getDescription())
                .group_category(requestDto.getGroupCategory())
                .location_category(requestDto.getLocationCategory())
                .default_authority(requestDto.getDefaultAuthority())
                .build();

        mapRepository.save(map);

        MapParticipation mapParticipation = MapParticipation.builder()
                .map(map)
                .user(user)
                .authority(MapAuthority.ALL)
                .role(MapRole.OWNER)
                .build();

        map.getParticipations().add(mapParticipation);

        return MapResponseDTO.Create.builder()
                .mapId(map.getId())
                .title(map.getTitle())
                .description(map.getDescription())
                .createUserId(user.getId())
                .createdAt(map.getCreatedAt())
                .build();
    }

    @Transactional
    public MapResponseDTO.UpdateTitle updateTitle(MapRequestDTO.UpdateTitle requestDto, Long mapId){
        Long userId = AuthenticationUtil.getAuthenticatedUserId();
        log.debug("Security Context에 저장되어있는 userId는 {}입니다.", userId);

        // 해당 지도가 존재하는지 확인
        mapRepository.findById(mapId)
                .orElseThrow(() -> new MapExceptionHandler(ErrorStatus.MAP_NOT_EXISTS));

        //유저가 해당 지도에 참여 중인지 확인
        MapParticipation mapParticipation = mapParticipationRepository.findByMapIdAndUserId(mapId, userId)
                .orElseThrow(() -> new MapExceptionHandler(ErrorStatus.MAP_PARTICIPANT_NOT_FOUND));

        MapAuthority authority = mapParticipation.getAuthority();

        // 전체 or 편집 권한이 없는 경우
        if(authority != MapAuthority.ALL && authority != MapAuthority.EDIT){
            log.debug("지도 권한은 {}와 같습니다.",mapParticipation.getAuthority());
            throw new MapExceptionHandler(ErrorStatus.MAP_FORBIDDEN_AUTHORITY);
        }

        String title = requestDto.getTitle();
        mapParticipation.getMap().setTitle(title);

        return MapResponseDTO.UpdateTitle.builder()
                .mapId(mapParticipation.getMap().getId())
                .title(mapParticipation.getMap().getTitle())
                .build();
    }

    @Transactional
    public MapResponseDTO.UpdateDescription updateDescription(MapRequestDTO.UpdateDescription requestDto, Long mapId){
        Long userId = AuthenticationUtil.getAuthenticatedUserId();
        log.debug("Security Context에 저장되어있는 userId는 {}입니다.", userId);

        // 해당 지도가 존재하는지 확인
        mapRepository.findById(mapId)
                .orElseThrow(() -> new MapExceptionHandler(ErrorStatus.MAP_NOT_EXISTS));

        //유저가 해당 지도에 참여 중인지 확인
        MapParticipation mapParticipation = mapParticipationRepository.findByMapIdAndUserId(mapId, userId)
                .orElseThrow(() -> new MapExceptionHandler(ErrorStatus.MAP_PARTICIPANT_NOT_FOUND));

        MapAuthority authority = mapParticipation.getAuthority();

        // 전체 or 편집 권한이 없는 경우
        if(authority != MapAuthority.ALL && authority != MapAuthority.EDIT){
            log.debug("지도 권한은 {}와 같습니다.",mapParticipation.getAuthority());
            throw new MapExceptionHandler(ErrorStatus.MAP_FORBIDDEN_AUTHORITY);
        }

        String description = requestDto.getDescription();
        mapParticipation.getMap().setDescription(description);

        return MapResponseDTO.UpdateDescription.builder()
                .mapId(mapParticipation.getMap().getId())
                .description(mapParticipation.getMap().getDescription())
                .build();
    }
}
