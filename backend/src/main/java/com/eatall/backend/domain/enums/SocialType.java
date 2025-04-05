package com.eatall.backend.domain.enums;

import com.fasterxml.jackson.annotation.JsonCreator;
import lombok.AllArgsConstructor;

import java.util.Arrays;

//@AllArgsConstructor
public enum SocialType {
    NAVER(1),
    KAKAO(2)
    ;

    private final int code;

    SocialType(int code){
        this.code = code;
    }

    @JsonCreator
    public static SocialType fromCode(int code) {
        return Arrays.stream(SocialType.values())
                .filter(v -> v.code == code)
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Invalid social type code: " + code));
    }
}
