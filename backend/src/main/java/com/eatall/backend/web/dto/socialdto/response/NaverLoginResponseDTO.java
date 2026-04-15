package com.eatall.backend.web.dto.socialdto.response;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import io.swagger.v3.oas.annotations.media.Schema;

@Getter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class NaverLoginResponseDTO {
    private String resultcode;
    private String message;
    private Response response;

    @Getter
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    @Schema(name = "NaverLoginResponseDTO_Response")
    public static class Response {
        private String id;
        private String nickname;
        private String email;
        private String profile_image;
    }
}