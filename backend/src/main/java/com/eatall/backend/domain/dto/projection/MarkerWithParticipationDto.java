package com.eatall.backend.domain.dto.projection;

import com.eatall.backend.domain.entity.Marker;
import com.eatall.backend.domain.mapping.MapParticipation;
import lombok.AllArgsConstructor;
import lombok.Getter;

@Getter
@AllArgsConstructor
public class MarkerWithParticipationDto {
    private Marker marker;
    private MapParticipation participation;
}
