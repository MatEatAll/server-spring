package com.eatall.backend.service;

import com.eatall.backend.domain.enums.InvitationStatus;
import com.eatall.backend.domain.mapping.MapInvitation;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * #221 거절된 참여 요청을 다시 보낼 수 있는 시각. 서버 재요청 허용(reviveJoinRequest)과 남의 지도 목록 표시(searchOwnerMaps)가
 * 같은 함수·같은 상수(24시간)를 쓴다. 경계: 거절 시각 + 24시간이 되는 순간부터 허용(#198의 updatedAt.isAfter(now-24h)와 같음).
 */
@DisplayName("참여 요청 재요청 시각 (#221)")
class 참여_요청_재요청_시각_테스트 {

    private static final LocalDateTime DECLINED_AT = LocalDateTime.of(2026, 12, 30, 10, 15, 30);

    private MapInvitation record(InvitationStatus status, LocalDateTime updatedAt) {
        MapInvitation invitation = MapInvitation.builder().status(status).build();
        ReflectionTestUtils.setField(invitation, "updatedAt", updatedAt);
        return invitation;
    }

    @Test
    @DisplayName("거절 기록의 다시 요청할 수 있는 시각은 거절 시각(updatedAt) + 24시간이다")
    void 거절_시각_더하기_24시간() {
        assertThat(MapService.joinRequestRetryAvailableAt(record(InvitationStatus.DECLINED, DECLINED_AT)))
                .isEqualTo(LocalDateTime.of(2026, 12, 31, 10, 15, 30));
    }

    @Test
    @DisplayName("거절이 아니거나 거절 시각이 없으면 시각은 null(대기 없음)")
    void 거절_아니거나_시각_없으면_null() {
        assertThat(MapService.joinRequestRetryAvailableAt(record(InvitationStatus.PENDING, DECLINED_AT))).isNull();
        assertThat(MapService.joinRequestRetryAvailableAt(record(InvitationStatus.ACCEPTED, DECLINED_AT))).isNull();
        assertThat(MapService.joinRequestRetryAvailableAt(record(InvitationStatus.DECLINED, null))).isNull();
        assertThat(MapService.isJoinRequestRetryBlocked(record(InvitationStatus.DECLINED, null), DECLINED_AT)).isFalse();
        assertThat(MapService.isJoinRequestRetryBlocked(record(InvitationStatus.ACCEPTED, DECLINED_AT), DECLINED_AT)).isFalse();
    }

    @Test
    @DisplayName("경계: 23시간 59분 59초 뒤에는 막고, 정확히 24시간 뒤와 그 뒤에는 허용한다")
    void 경계_24시간() {
        MapInvitation declined = record(InvitationStatus.DECLINED, DECLINED_AT);

        assertThat(MapService.isJoinRequestRetryBlocked(declined, DECLINED_AT)).isTrue();
        assertThat(MapService.isJoinRequestRetryBlocked(declined, DECLINED_AT.plusHours(23).plusMinutes(59).plusSeconds(59))).isTrue();
        assertThat(MapService.isJoinRequestRetryBlocked(declined, DECLINED_AT.plusHours(24))).isFalse();
        assertThat(MapService.isJoinRequestRetryBlocked(declined, DECLINED_AT.plusHours(24).plusSeconds(1))).isFalse();
    }

    @Test
    @DisplayName("기다리는 시간은 #198과 같은 24시간 상수다")
    void 상수_24시간() {
        assertThat(MapService.JOIN_REQUEST_RETRY_AFTER).hasHours(24);
    }
}
