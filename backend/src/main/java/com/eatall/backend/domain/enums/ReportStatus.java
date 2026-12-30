package com.eatall.backend.domain.enums;

import com.eatall.backend.util.EnumText;

import java.util.Optional;

/**
 * 신고 처리 상태 (#204). PENDING(처리 대기) → RESOLVED(내리기 등 조치) 또는 DISMISSED(문제없음으로 기각).
 * 처리된 신고를 같은 사람이 다시 하면 같은 행을 PENDING으로 되살린다.
 */
public enum ReportStatus {
    PENDING,
    RESOLVED,
    DISMISSED;

    public static Optional<ReportStatus> from(String text) {
        return EnumText.parse(ReportStatus.class, text);
    }
}
