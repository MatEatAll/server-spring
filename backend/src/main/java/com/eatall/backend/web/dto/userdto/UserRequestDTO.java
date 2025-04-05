package com.eatall.backend.web.dto.userdto;

import com.eatall.backend.domain.enums.SocialType;
import lombok.*;

public class UserRequestDTO {

    /*
    * 회원가입 요청 DTO
    * */
    @Getter
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class SignUp{
        private String encryptedAes;
        private String encryptedToken;
        private String nickname;
        private String sessionId;
        private SocialType social_platform; //카카오 - 1, 네이버 - 2
    }

    /*
    * 로그인 요청 DTO
    * */
}