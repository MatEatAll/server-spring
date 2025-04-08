package com.eatall.backend.service;

import com.eatall.backend.apiPayload.code.status.ErrorStatus;
import com.eatall.backend.apiPayload.exception.handler.UserExceptionHandler;
import com.eatall.backend.domain.entity.Map;
import com.eatall.backend.domain.entity.User;
import com.eatall.backend.domain.enums.MapAuthority;
import com.eatall.backend.domain.enums.MapRole;
import com.eatall.backend.domain.mapping.MapParticipation;
import com.eatall.backend.repository.MapRepository;
import com.eatall.backend.repository.UserRepository;
import com.eatall.backend.web.dto.mapdto.MapRequestDTO;
import com.eatall.backend.web.dto.mapdto.MapResponseDTO;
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

    @Transactional
    public MapResponseDTO.Create createMap(Long userId, MapRequestDTO.Create requestDto){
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
}
