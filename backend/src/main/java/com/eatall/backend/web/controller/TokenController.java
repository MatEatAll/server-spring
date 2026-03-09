package com.eatall.backend.web.controller;

import com.eatall.backend.apiPayload.ApiResponse;
import com.eatall.backend.web.dto.tokendto.TokenRequestDTO;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.*;
import com.eatall.backend.service.TokenService;

@Tag(name = "Token", description = "토큰 관련 API")
@Slf4j
@RestController
@RequestMapping("/api/token")
@RequiredArgsConstructor
public class TokenController {
    private final TokenService tokenService;

    @Operation(
            summary = "공개키 발급",
            description = "서버, 클라이언트 간 암호화 통신에 필요한 공개키를 발급합니다. 응답으로 RSA 공개키와 세션 ID가 포함됩니다."
    )
    @GetMapping("/public-key")
    public ApiResponse<?> getPublicKey( ){
        return ApiResponse.onSuccess(tokenService.issuePublicKey());
    }

    @Operation(
            summary = "토큰 재발급",
            description = "만료된 Access Token을 Refresh Token을 이용해 재발급합니다. Refresh Token의 유효성이 검증되어야만 새로운 Access Token, Refresh Token이 발급됩니다."
    )
    @PostMapping("/refresh")
    public ApiResponse<?> reissueServiceToken(
            @RequestBody TokenRequestDTO.Reissue requestDto){
        return ApiResponse.onSuccess(tokenService.reissueServiceToken(requestDto));
    }

    @Operation(
            summary = "로그아웃",
            description = "사용자의 Refresh Token을 삭제하고 Access Token을 블랙리스트에 등록하여 로그아웃 처리합니다."
    )
    @PostMapping("/logout")
    public ApiResponse<?> logout(@RequestHeader("Authorization") String bearerToken) {
        String accessToken = bearerToken.substring(7).trim();
        tokenService.logout(accessToken);
        return ApiResponse.onSuccess("로그아웃 성공");
    }
}
