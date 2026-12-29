package com.eatall.backend.domain.enums;

public enum NotificationType {
    MAP_INVITATION,
    MARKER_CREATED,
    REVIEW_CREATED,
    CHAT_MESSAGE_RECEIVED,
    NOTICE_CREATED,
    INQUIRY_ANSWERED,
    // #198 지도 참여 요청 (뒤에만 붙인다)
    MAP_JOIN_REQUEST,
    MAP_JOIN_ACCEPTED
}
