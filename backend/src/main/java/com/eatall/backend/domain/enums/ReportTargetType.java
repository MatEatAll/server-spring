package com.eatall.backend.domain.enums;

import com.eatall.backend.util.EnumText;

import java.util.Optional;

/**
 * 신고 대상 종류 (#204). DB(report.target_type)에 이름을 글자 칸으로 저장하므로 기존 이름을 바꾸지 말고 새 종류는 뒤에 붙인다.
 */
public enum ReportTargetType {
    REVIEW,
    MARKER,
    MAP,
    USER;

    public static Optional<ReportTargetType> from(String text) {
        return EnumText.parse(ReportTargetType.class, text);
    }
}
