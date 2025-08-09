package com.eatall.backend.web.dto.adminDto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.util.Date;

public class AdminResponseDTO {

    /** 지도 생성 결과 응답 DTO */
    @Getter
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class Login{
        private String accessToken;
        private String refreshToken;
        private Date accessTokenExpireAt;
        private Date refreshTokenExpireAt;
    }
}
