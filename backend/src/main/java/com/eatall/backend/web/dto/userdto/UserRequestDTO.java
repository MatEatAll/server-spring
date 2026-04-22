package com.eatall.backend.web.dto.userdto;

import com.eatall.backend.domain.enums.ImageType;
import com.eatall.backend.domain.enums.ProfileImageSource;
import com.eatall.backend.domain.enums.SocialType;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.*;

public class UserRequestDTO {

    /*
    * 인증 처리 요청 DTO
    * */
//    @Getter
//    @Builder
//    @NoArgsConstructor
//    @AllArgsConstructor
//    public static class Authorization{
//        private String encryptedAes;
//        private String encryptedToken;
//        private String nickname;
//        private String sessionId; //RSA 개인키 조회용 id
//        private SocialType socialType; //KAKAO 또는 NAVER
//    }

    @Getter
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    @Schema(name = "UserRequestDTO_Authentication")
    public static class Authentication {
        private String socialAccessToken;
        private String nickname;
        private SocialType socialType;
    }

    @Getter
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    @Schema(name = "UserRequestDTO_UpdateFcmToken")
    public static class UpdateFcmToken {
        private String fcmToken;
    }

    @Getter
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    @Schema(name = "UserRequestDTO_UpdateNotificationSetting")
    public static class UpdateNotificationSetting {
        private Boolean isNotificationEnabled;
    }

    @Getter
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    @Schema(name = "UserRequestDTO_UpdateProfileImage")
    public static class UpdateProfileImage {
        private ProfileImageSource imageSource;
        private ImageType customImageType;
    }
}
