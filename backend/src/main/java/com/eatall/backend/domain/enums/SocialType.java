package com.eatall.backend.domain.enums;

public enum SocialType {
    NAVER,
    KAKAO
    ;

//    private final int code;
//
//    SocialType(int code){
//        this.code = code;
//    }
//
//    @JsonCreator
//    public static SocialType fromCode(int code) {
//        return Arrays.stream(SocialType.values())
//                .filter(v -> v.code == code)
//                .findFirst()
//                .orElseThrow(() -> new IllegalArgumentException("Invalid social type code: " + code));
//    }
}
