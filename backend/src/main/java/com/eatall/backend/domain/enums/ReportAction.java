package com.eatall.backend.domain.enums;

import com.eatall.backend.util.EnumText;

import java.util.Optional;

/**
 * 관리자 신고 처리 조치 (#204, 안 M1).
 * - REMOVE: 리뷰 삭제 / 마커 하드 삭제(그 마커 리뷰 포함) / 지도 가리기(제목·설명·대표 사진). 사용자에는 쓸 수 없음.
 * - REMOVE_PICTURES: 리뷰 사진(지정한 것, 없으면 전부) / 지도 대표 사진 / 사용자 프로필 사진(기본 그림). 마커에는 쓸 수 없음.
 * - DISMISS: 문제없음으로 기각(대상은 그대로).
 */
public enum ReportAction {
    REMOVE,
    REMOVE_PICTURES,
    DISMISS;

    public static Optional<ReportAction> from(String text) {
        return EnumText.parse(ReportAction.class, text);
    }

    /** 이 대상에 쓸 수 있는 조치인지 */
    public boolean isAllowedFor(ReportTargetType targetType) {
        return switch (this) {
            case REMOVE -> targetType != ReportTargetType.USER;
            case REMOVE_PICTURES -> targetType != ReportTargetType.MARKER;
            case DISMISS -> true;
        };
    }
}
