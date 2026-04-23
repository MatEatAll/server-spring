package com.eatall.backend.web.dto.userdto;

import com.eatall.backend.domain.enums.ImageType;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.util.Date;

import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;

public class UserResponseDTO {
    /*
    * 인가 처리 응답 DTO
    * */
    @Getter
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    @Schema(name = "UserResponseDTO_Authorization")
    public static class Authorization{
        private String accessToken;
        private String refreshToken;
        private Date accessTokenExpireAt;
        private Date refreshTokenExpireAt;
    }

    /*
     * 유저명 검색 DTO
     * */
    @Getter
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    @Schema(name = "UserResponseDTO_Search")
    public static class Search{
        private List<SearchUserInfo> userInfoList;

        @Getter
        @Builder
        @NoArgsConstructor
        @AllArgsConstructor
        @Schema(name = "UserResponseDTO_SearchUserInfo")
        public static class SearchUserInfo{
            //유저 아이디
            private Long id;

            //유저 닉네임
            private String nickname;

            //유저 프로필 사진
            private String profileImage;

        }
    }

    @Getter
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    @Schema(name = "UserResponseDTO_ProfileImage")
    public static class ProfileImage {
        private Long id;
        private String profileImageUrl;
        private ImageType customImageType;
    }
}
