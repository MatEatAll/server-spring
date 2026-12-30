package com.eatall.backend.domain.enums;

import java.util.Arrays;
import java.util.Locale;
import java.util.Optional;

/**
 * 동의를 저장하는 약관 종류 (#204). DB(user_terms_agreement.terms_type)에 이름을 글자 칸으로 저장하므로
 * 기존 이름을 바꾸지 말고 새 종류(위치정보·마케팅 등)는 뒤에 붙인다. 조회 응답도 이 순서로 준다.
 */
public enum TermsType {
    TERMS_OF_SERVICE,   // 이용약관
    PRIVACY_POLICY,     // 개인정보 처리방침
    AGE_OVER_14         // 만 14세 이상 확인
    ;

    /**
     * 요청 문자열을 종류로 바꾼다. 앞뒤 공백을 빼고 대소문자를 가리지 않는다. 없는 값이면 빈 값.
     */
    public static Optional<TermsType> from(String text) {
        if (text == null) {
            return Optional.empty();
        }
        String name = text.strip().toUpperCase(Locale.ROOT);
        return Arrays.stream(values()).filter(type -> type.name().equals(name)).findFirst();
    }
}
