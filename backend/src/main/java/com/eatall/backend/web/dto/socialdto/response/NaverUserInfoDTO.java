package com.eatall.backend.web.dto.socialdto.response;

import lombok.Builder;
import lombok.Getter;

@Getter
@Builder
public class NaverUserInfoDTO {
    private String id;
    private String username;
    private String email;
    private String profileImage;

    public static NaverUserInfoDTO fromNaverResponse(NaverApiResponseDTO response) {
        NaverApiResponseDTO.Item item = response.getResponse();
        return NaverUserInfoDTO.builder()
                .id(item.getId())
                .nickname(item.getNickname())
                .email(item.getEmail())
                .profileImage(item.getProfile_image())
                .build();
    }
}
