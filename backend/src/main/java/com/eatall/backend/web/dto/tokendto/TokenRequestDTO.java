package com.eatall.backend.web.dto.tokendto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

public class TokenRequestDTO {

    @Getter
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class ReissueRequestDTO {
        private String accessToken;
        private String refreshToken;
    }
}
