package com.eatall.backend.web.dto.userdto;

import com.eatall.backend.domain.enums.ImageType;
import com.eatall.backend.domain.enums.ProfileImageType;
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
            private ProfileImageInfo profileImage;

        }
    }

    @Getter
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    @Schema(name = "UserResponseDTO_ProfileImageInfo")
    public static class ProfileImageInfo {
        @Schema(description = "프로필 이미지 종류. CUSTOM은 사전 정의 Enum 이미지, UPLOADED는 업로드 파일 또는 외부 URL 이미지를 의미합니다.")
        private ProfileImageType imageSource;

        @Schema(description = "imageSource가 UPLOADED일 때 사용하는 실제 프로필 이미지 URL")
        private String profileImageUrl;

        @Schema(description = "imageSource가 CUSTOM일 때 사용하는 커스텀 프로필 이미지 Enum")
        private ImageType customImageType;
    }

    @Getter
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    @Schema(name = "UserResponseDTO_ProfileImage")
    public static class ProfileImage {
        private Long id;

        @Schema(description = "프로필 이미지 종류. CUSTOM은 사전 정의 Enum 이미지, UPLOADED는 업로드 파일 또는 외부 URL 이미지를 의미합니다.")
        private ProfileImageType imageSource;

        @Schema(description = "imageSource가 UPLOADED일 때 사용하는 실제 프로필 이미지 URL")
        private String profileImageUrl;

        @Schema(description = "imageSource가 CUSTOM일 때 사용하는 커스텀 프로필 이미지 Enum")
        private ImageType customImageType;
    }
}
