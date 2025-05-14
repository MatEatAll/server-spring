package com.eatall.backend.web.dto.userdto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.util.List;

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

    /*
     * 유저명 검색 DTO
     * */
    @Getter
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class Search{
        private List<SearchUserInfo> userInfoList;

        @Getter
        @Builder
        @NoArgsConstructor
        @AllArgsConstructor
        public static class SearchUserInfo{
            //유저 아이디
            private Long id;

            //유저 닉네임
            private String nickname;

            //유저 프로필 사진
            private String profileImage;

        }
    }
}
