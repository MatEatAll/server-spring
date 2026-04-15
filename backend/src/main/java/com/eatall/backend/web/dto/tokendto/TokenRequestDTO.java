package com.eatall.backend.web.dto.tokendto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import io.swagger.v3.oas.annotations.media.Schema;

public class TokenRequestDTO {

    @Getter
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    @Schema(name = "TokenRequestDTO_Reissue")
    public static class Reissue{
        private String refreshToken;
    }
}
