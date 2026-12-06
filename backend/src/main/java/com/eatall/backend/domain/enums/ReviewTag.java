package com.eatall.backend.domain.enums;

import com.fasterxml.jackson.annotation.JsonCreator;

import java.util.Arrays;

public enum ReviewTag {
    UNCOMFORTABLE_SPACE(1), // 공간이 쾌적하지 않아요
    BAD_TASTE(2), // 음식 맛이 별로예요
    SMALL_FOOD_QUANTITY(3), // 음식 양이 적어요
    UNFRIENDLY(4), // 불친절해요
    TOO_EXPENSIVE(5), // 너무 비싸요
    LONG_COOKING_TIME(6), // 조리시간이 너무 길어요
    BAD_HYGIENE(7) // 위생이 안 좋아요
    ;

    private final int code;

    ReviewTag(int code) {
        this.code = code;
    }

    /**
     * JSON 요청의 태그를 변환한다. 번호(1, "1")와 이름("UNCOMFORTABLE_SPACE")을 모두 받는다.
     * 리뷰 등록은 번호, 수정 명세는 이름으로 되어 있어 둘 다 허용한다 (#155).
     */
    @JsonCreator(mode = JsonCreator.Mode.DELEGATING)
    public static ReviewTag from(Object value) {
        if (value instanceof Number number) {
            return fromCode(number.intValue());
        }
        if (value instanceof String text) {
            return fromText(text);
        }
        throw new IllegalArgumentException("Invalid Review Tag: " + value);
    }

    /**
     * 번호 문자열("1") 또는 이름("UNCOMFORTABLE_SPACE", 대소문자 무관)을 태그로 변환한다.
     */
    public static ReviewTag fromText(String text) {
        String trimmed = text == null ? "" : text.trim();
        if (trimmed.matches("\\d+")) {
            return fromCode(Integer.parseInt(trimmed));
        }
        return Arrays.stream(ReviewTag.values())
                .filter(v -> v.name().equalsIgnoreCase(trimmed))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Invalid Review Tag: " + text));
    }

    public static ReviewTag fromCode(int code) {
        return Arrays.stream(ReviewTag.values())
                .filter(v -> v.code == code)
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Invalid Review Tag code: " + code));
    }
}
