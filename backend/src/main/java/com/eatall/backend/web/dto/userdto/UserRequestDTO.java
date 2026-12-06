package com.eatall.backend.web.dto.userdto;

import com.eatall.backend.domain.enums.ImageType;
import com.eatall.backend.domain.enums.ProfileImageType;
import com.eatall.backend.domain.enums.SocialType;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.*;

public class UserRequestDTO {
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
    @Setter // @ModelAttribute는 기본 생성자 + setter로 쿼리·폼 값을 채운다 (#138)
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    @Schema(name = "UserRequestDTO_UpdateProfileImage")
    public static class UpdateProfileImage {
        @Schema(description = "프로필 이미지 종류. CUSTOM은 사전 정의 Enum 이미지, UPLOADED는 업로드 파일 또는 외부 URL 이미지를 의미합니다.")
        private ProfileImageType imageSource;

        @Schema(description = "imageSource가 CUSTOM일 때 사용할 커스텀 프로필 이미지 Enum")
        private ImageType customImageType;
    }
}
