package com.eatall.backend.web.dto.tokendto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.util.Date;
import io.swagger.v3.oas.annotations.media.Schema;

public class TokenResponseDTO {

    @Getter
    @Builder
    @AllArgsConstructor
    @NoArgsConstructor
    @Schema(name = "TokenResponseDTO_PublicKeyResponseDTO")
    public static class PublicKeyResponseDTO {
        private String sessionId;
        private String publicKey;
    }

    @Getter
    @Builder
    @AllArgsConstructor
    @NoArgsConstructor
    @Schema(name = "TokenResponseDTO_Reissue")
    public static class Reissue{
        private String accessToken;
        private String refreshToken;
        private Date accessTokenExpireAt;
        private Date refreshTokenExpireAt;
    }
}
