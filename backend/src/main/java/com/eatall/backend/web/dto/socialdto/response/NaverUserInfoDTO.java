package com.eatall.backend.web.dto.socialdto.response;

import lombok.Builder;
import lombok.Getter;

@Getter
@Builder
public class NaverUserInfoDTO {
    private String id;
    private String nickname;
    private String email;
    private String profileImage;

    public static NaverUserInfoDTO fromNaverResponse(NaverLoginResponseDTO response) {
        NaverLoginResponseDTO.Response userResponse = response.getResponse();
        return NaverUserInfoDTO.builder()
                .id(userResponse.getId())
                .nickname(userResponse.getNickname())
                .email(userResponse.getEmail())
                .profileImage(userResponse.getProfile_image())
                .build();
    }
}
