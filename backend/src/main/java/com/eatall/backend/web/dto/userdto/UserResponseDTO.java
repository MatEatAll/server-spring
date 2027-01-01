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

    /*
     * 내 정보 조회 DTO (GET /api/user/me)
     * */
    @Getter
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    @Schema(name = "UserResponseDTO_MyInfo")
    public static class MyInfo {
        @Schema(description = "내 유저 아이디")
        private Long userId;

        @Schema(description = "내 닉네임")
        private String nickname;

        @Schema(description = "내 프로필 이미지. 지도 목록·유저 검색 응답의 profileImage와 같은 형태와 규칙")
        private ProfileImageInfo profileImage;

        @Schema(description = "푸시 알림 수신 여부")
        private Boolean isNotificationEnabled;
    }

    /*
     * 내 글 개수 DTO (GET /api/user/me/content-counts, #227). 탈퇴 화면 안내용: 탈퇴 때 영향을 받는 수.
     * */
    @Getter
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    @Schema(name = "UserResponseDTO_ContentCounts")
    public static class ContentCounts {
        @Schema(description = "내가 쓴 리뷰 수. 지운 마커 위 리뷰까지 모두 셉니다(GET /api/reviews/my 길이와 같음).", example = "12")
        private long reviewCount;

        @Schema(description = "내가 등록한 마커 수. 지운(복구 대기) 마커까지 모두 셉니다. 그래서 GET /api/markers/my 길이(지우지 않은 마커만)와 다를 수 있습니다.", example = "5")
        private long markerCount;

        @Schema(description = "나 혼자 참여한 지도 수(그 지도의 멤버가 나 하나뿐, 소유자·멤버 역할 무관). 탈퇴하면 남기기·지우기 선택과 관계없이 지워집니다.", example = "1")
        private long soloMapCount;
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
