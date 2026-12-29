package com.eatall.backend.service.validator;

import com.eatall.backend.apiPayload.code.status.ErrorStatus;
import com.eatall.backend.apiPayload.exception.handler.MapParticipationExceptionHandler;
import com.eatall.backend.domain.enums.MapAuthority;
import com.eatall.backend.domain.mapping.MapParticipation;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.Arrays;

@Slf4j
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

    /**
     * 마커 등록·리뷰 작성 권한 확인 (#190)
     * - 참여하지 않았으면 MAP403-1, READ면 MAP400-2(MAP_FORBIDDEN_AUTHORITY). EDIT·ALL은 통과.
     * - authority가 비어 있는(null) 예전 참여 행은 #190 이전처럼 통과시킨다(갑자기 막히지 않도록, 작성자 요청).
     *   컬럼은 NOT NULL이라 정상 데이터에서는 오지 않으며, 들어오면 경고 로그로 남겨 확인할 수 있게 한다.
     */
    public void validateMapWriteAuthority(MapParticipation participation) {
        validateMapParticipation(participation);

        if (participation.getAuthority() == null) {
            log.warn("[MapValidator - validateMapWriteAuthority] 지도 참여(ID: {})의 권한이 비어 있어 기존처럼 쓰기를 허용함",
                    participation.getId());
            return;
        }

        validateMapAuthority(participation, MapAuthority.EDIT, MapAuthority.ALL);
    }
}
