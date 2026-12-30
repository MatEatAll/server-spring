package com.eatall.backend.domain.enums;

import com.eatall.backend.util.EnumText;

import java.util.Optional;

/**
 * 신고 이유 (#204, 설계 §2-2). 네 종류 대상 모두 같은 목록을 쓴다. 이유 목록 API는 두지 않는다(PL 결정 4, 앱 고정 목록).
 * DB(report.reason)에 이름을 글자 칸으로 저장하므로 기존 이름을 바꾸지 말고 새 이유는 뒤에만 붙인다.
 */
public enum ReportReason {
    SPAM,        // 광고·도배
    ABUSE,       // 욕설·비방·혐오
    SEXUAL,      // 음란·선정적인 내용
    VIOLENCE,    // 폭력·위협
    ILLEGAL,     // 불법 정보·위험한 행동
    PRIVACY,     // 개인정보 노출
    FALSE_INFO,  // 거짓 정보
    OTHER;       // 기타

    public static Optional<ReportReason> from(String text) {
        return EnumText.parse(ReportReason.class, text);
    }
}
