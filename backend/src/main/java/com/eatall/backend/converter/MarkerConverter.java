package com.eatall.backend.converter;

import com.eatall.backend.domain.entity.Marker;
import com.eatall.backend.web.dto.markerdto.MarkerResponseDTO;

import java.util.List;
import java.util.stream.Collectors;

public class MarkerConverter {
    public static MarkerResponseDTO.Create toCreateDTO(Marker marker) {
        return MarkerResponseDTO.Create.builder()
                .markerId(marker.getId())
                .mapId(marker.getMap().getId())
                .name(marker.getName())
                .foodCategory(marker.getFoodCategory())
                .roadAddress(marker.getRoadAddress())
                .mapX(marker.getMapX())
                .mapY(marker.getMapY())
                .createUserId(marker.getUser().getId())
                .createdAt(marker.getCreatedAt())
                .build();
    }

    public static MarkerResponseDTO.Info toInfoDTO(Marker marker) {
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

    public static List<MarkerResponseDTO.Info> toInfoDTOList(List<Marker> markers) {
        return markers.stream()
                .map(MarkerConverter::toInfoDTO)
                .collect(Collectors.toList());
    }
}
