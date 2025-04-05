package com.eatall.backend.web.dto.tokendto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

public class TokenResponseDTO {

    @Getter
    @Builder
    @AllArgsConstructor
    @NoArgsConstructor
    public static class PublicKeyResponseDTO {
        private String sessionId;
        private String publicKey;
    }

    @Getter
    @Builder
    @AllArgsConstructor
    @NoArgsConstructor
    public static class ReissueResponseDTO{
        private String accessToken;
        private String refreshToken;
        private long accessTokenExpireAt;
        private long refreshTokenExpireAt;
    }
}
