package com.eatall.backend.web.dto.userdto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

public class UserResponseDTO {

    /*
    * 회원가입 응답 DTO
    * */
    @Getter
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class SignUp{
        private String accessToken;
        private String refreshToken;
        private long accessTokenExpireAt;
        private long refreshTokenExpireAt;
    }

    /*
    * 로그인 응답 DTO
    * */
    @Getter
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class Login{
        private String accessToken;
        private String refreshToken;
    }
}
