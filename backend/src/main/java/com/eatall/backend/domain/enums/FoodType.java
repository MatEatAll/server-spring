package com.eatall.backend.domain.enums;

import com.fasterxml.jackson.annotation.JsonCreator;

import java.util.Arrays;

public enum FoodType {
    KOREAN(1), //한식
    JAPANESE(2), //일식
    CHINESE(3), //중식
    WESTERN(4), //양식
    CHICKEN(5), //치킨
    BUNSIK(6), // 김밥, 떡볶이 등 분식
    BBQ(7), // 구이 요리
    SEAFOOD(8), //해산물, 회
    ASIAN(9), //한식, 일식, 중식을 제외한 아시아 요리
    CAFE(10), // 카페, 빵집
    SALAD(11), //샐러드
    DRINKS(12),
    ETC(13)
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