package com.eatall.backend.web.dto.adminDto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

public class AdminRequestDTO {

    /**
     * 관리자 회원가입 DTO
     */
    @Getter
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class Login{
        private String adminName;
        private String password;
    }
}
