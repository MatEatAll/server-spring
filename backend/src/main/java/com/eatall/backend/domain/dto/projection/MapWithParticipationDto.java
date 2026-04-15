package com.eatall.backend.domain.dto.projection;

import com.eatall.backend.domain.entity.Map;
import com.eatall.backend.domain.mapping.MapParticipation;
import lombok.AllArgsConstructor;
import lombok.Getter;

@Getter
@AllArgsConstructor
public class MapWithParticipationDto {
    private Map map;
    private MapParticipation participation;
}
