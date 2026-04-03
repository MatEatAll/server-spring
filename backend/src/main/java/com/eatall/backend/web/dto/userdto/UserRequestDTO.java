package com.eatall.backend.web.dto.userdto;

import com.eatall.backend.domain.enums.SocialType;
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
//        private SocialType socialType; //카카오 - 1, 네이버 - 2
//    }

    @Getter
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class Authentication {
        private String socialAccessToken;
        private String nickname;
        private SocialType socialType;
    }

    @Getter
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class UpdateFcmToken {
        private String fcmToken;
    }

    @Getter
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class UpdateNotificationSetting {
        private Boolean isNotificationEnabled;
    }
}
