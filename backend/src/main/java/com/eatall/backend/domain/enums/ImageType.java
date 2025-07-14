package com.eatall.backend.domain.enums;

import com.fasterxml.jackson.annotation.JsonCreator;

import java.util.Arrays;

public enum ImageType {
    CAT(1),
    LION(2),
    DUCK(3),
    FOX(4),
    RACCOON(5),
    ;

    private final int code;

    ImageType(int code){
        this.code = code;
    }

    @JsonCreator
    public static ImageType fromCode(int code) {
        return Arrays.stream(ImageType.values())
                .filter(v -> v.code == code)
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Invalid Image type code: " + code));
    }
}
