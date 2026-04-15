package com.eatall.backend.web.dto.adminDto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import io.swagger.v3.oas.annotations.media.Schema;

public class AdminRequestDTO {

    /**
     * 관리자 회원가입 DTO
     */
    @Getter
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    @Schema(name = "AdminRequestDTO_Login")
    public static class Login{
        private String adminName;
        private String password;
    }
}
