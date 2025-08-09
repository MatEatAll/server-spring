package com.eatall.backend.web.controller;

import com.eatall.backend.apiPayload.ApiResponse;
import com.eatall.backend.service.AdminService;
import com.eatall.backend.web.dto.adminDto.AdminRequestDTO;
import com.eatall.backend.web.dto.adminDto.AdminResponseDTO;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "Admin", description = "관리자 로그인, 채팅 등 관리자 관련 API")
@Slf4j
@RestController
@RequestMapping("/admin")
@RequiredArgsConstructor
public class AdminController {
    private final AdminService adminService;

    @Operation(
            summary = "관리자용 웹 로그인",
            description = "관리자 계정으로 로그인하여 인증 토큰을 발급받습니다. 로그인 성공 시 Access Token과 Refresh Token이 함께 반환됩니다."
    )
    @PostMapping("/login")
    public ApiResponse<AdminResponseDTO.Login> loginAdmin(@RequestBody AdminRequestDTO.Login requestDto){

        return ApiResponse.onSuccess(adminService.login(requestDto));
    }
}