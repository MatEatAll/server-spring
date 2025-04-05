package com.eatall.backend.web.dto.socialdto.response;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Getter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class KakaoUserInfoDTO {
    private String sub;
    private String nickname;
    private String picture;
    private String email;
    private boolean email_verified;
}
