package com.eatall.backend.domain.enums;

/**
 * 조회자가 지도 소유자에게 보낸 참여 요청(지도 공유 요청)의 상태.
 * 응답 전용 값이며 DB에 저장하지 않는다. 요청이 없으면 NONE.
 */
public enum MapJoinRequestStatus {
    NONE,     // 요청한 적 없음
    PENDING,  // 수락 대기
    ACCEPTED, // 수락됨
    DECLINED; // 거절됨

    public static MapJoinRequestStatus from(InvitationStatus status) {
        if (status == null) {
            return NONE;
        }
        return switch (status) {
            case PENDING -> PENDING;
            case ACCEPTED -> ACCEPTED;
            case DECLINED -> DECLINED;
        };
    }
}
