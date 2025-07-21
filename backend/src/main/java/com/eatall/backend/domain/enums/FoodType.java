package com.eatall.backend.domain.enums;

import com.fasterxml.jackson.annotation.JsonCreator;

import java.util.Arrays;

public enum FoodType {
    KOREAN(1), //한식
    JAPANESE(2), //일식
    CHINESE(3), //중식
    WESTERN(4), //양식
    FAST_FOOD(5), //패스트푸드
    BUNSIK(6), // 김밥, 떡볶이 등 분식
    BBQ(7), // 구이 요리
    SEAFOOD(8), //해산물, 회
    FUSION(9), //퓨전요리, 기타
    CAFE(10), // 카페
    BAKERY(11), // 빵집
    ETC(12)
    ;

    private final int code;

    FoodType(int code){
        this.code = code;
    }

    @JsonCreator
    public static FoodType fromCode(int code) {
        return Arrays.stream(FoodType.values())
                .filter(v -> v.code == code)
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Invalid Food type code: " + code));
    }
}