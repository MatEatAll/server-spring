package com.eatall.backend.web.controller;

import com.eatall.backend.apiPayload.ApiResponse;
import com.eatall.backend.service.AdminService;
import com.eatall.backend.web.dto.adminDto.AdminRequestDTO;
import com.eatall.backend.web.dto.adminDto.AdminResponseDTO;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

// Lets an admin act as any user, so it only exists on servers that opt in (test server).
@Tag(name = "Admin", description = "관리자 로그인, 채팅 등 관리자 관련 API")
@RestController
@RequestMapping("/admin")
@RequiredArgsConstructor
@ConditionalOnProperty(name = "admin.test-token.enabled", havingValue = "true")
public class AdminTestTokenController {

    private final AdminService adminService;

    @Operation(
            summary = "테스트용 유저 토큰 발급 (관리자 전용, 테스트 서버 전용)",
            description = "관리자 토큰으로 호출하면 지정한 유저의 Access Token과 Refresh Token을 발급합니다. "
                    + "소셜 로그인 없이 특정 유저로 API를 테스트할 때 사용합니다. admin.test-token.enabled=true 인 서버에서만 동작합니다."
    )
    @PostMapping("/test-token")
    public ApiResponse<AdminResponseDTO.Login> issueTestToken(@Valid @RequestBody AdminRequestDTO.TestToken requestDto) {
        return ApiResponse.onSuccess(adminService.issueTestToken(requestDto.getUserId()));
    }
}
