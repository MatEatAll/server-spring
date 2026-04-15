package com.eatall.backend.domain.dto.projection;

import com.eatall.backend.domain.entity.Review;
import com.eatall.backend.domain.mapping.MapParticipation;
import lombok.AllArgsConstructor;
import lombok.Getter;

@Getter
@AllArgsConstructor
public class ReviewWithParticipationDto {
    private Review review;
    private MapParticipation participation;
}
