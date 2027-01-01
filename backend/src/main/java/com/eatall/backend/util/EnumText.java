package com.eatall.backend.util;

import java.util.Arrays;
import java.util.Locale;
import java.util.Optional;

/**
 * 요청 문자열을 enum으로 바꾼다(#204 신고). 앞뒤 공백을 빼고 대소문자를 가리지 않는다. 없는 값·null이면 빈 값.
 * enum으로 직접 받으면 없는 값이 Spring 기본 400(ApiResponse 형식 아님)이 되어 앱이 code로 구분할 수 없으므로,
 * 문자열로 받아 서비스에서 이 도구로 바꾸고 정해진 오류 코드를 낸다.
 */
public final class EnumText {

    private EnumText() {
    }

    public static <E extends Enum<E>> Optional<E> parse(Class<E> type, String text) {
        if (text == null) {
            return Optional.empty();
        }
        String name = text.strip().toUpperCase(Locale.ROOT);
        return Arrays.stream(type.getEnumConstants()).filter(value -> value.name().equals(name)).findFirst();
    }
}
