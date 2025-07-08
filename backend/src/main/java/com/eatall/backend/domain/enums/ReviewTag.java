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
    BAD_hygiene(7) // 위생이 안 좋아요
    ;

    private final int code;

    ReviewTag(int code) {
        this.code = code;
    }

    @JsonCreator
    public static ReviewTag fromCode(int code) {
        return Arrays.stream(ReviewTag.values())
                .filter(v -> v.code == code)
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Invalid Review Tag code: " + code));
    }
}
