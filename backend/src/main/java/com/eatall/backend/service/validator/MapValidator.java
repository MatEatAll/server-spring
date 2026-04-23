package com.eatall.backend.service.validator;

import com.eatall.backend.apiPayload.code.status.ErrorStatus;
import com.eatall.backend.apiPayload.exception.handler.MapParticipationExceptionHandler;
import com.eatall.backend.domain.enums.MapAuthority;
import com.eatall.backend.domain.mapping.MapParticipation;
import org.springframework.stereotype.Component;

import java.util.Arrays;

@Component
public class MapValidator {

    /**
     * 지도에 참가하고 있는지 단순 확인
     */
    public void validateMapParticipation(MapParticipation participation) {
        if (participation == null) {
            throw new MapParticipationExceptionHandler(ErrorStatus.MAP_PARTICIPATION_NOT_FOUND);
        }
    }

    /**
     * 지도에서의 특정 권한을 가지고 있는지 확인
     */
    public void validateMapAuthority(MapParticipation participation, MapAuthority... requiredAuthorities) {
        validateMapParticipation(participation);

        boolean hasAuthority = Arrays.asList(requiredAuthorities).contains(participation.getAuthority());
        if (!hasAuthority) {
            throw new MapParticipationExceptionHandler(ErrorStatus.MAP_FORBIDDEN_AUTHORITY);
        }
    }
}
