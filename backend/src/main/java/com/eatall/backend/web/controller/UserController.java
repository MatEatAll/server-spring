package com.eatall.backend.web.controller;

import com.eatall.backend.apiPayload.ApiResponse;
import com.eatall.backend.service.UserService;
import com.eatall.backend.web.dto.userdto.UserRequestDTO;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.*;

@Tag(name = "User", description = "유저 관련 API")
@Slf4j
@RestController
@RequestMapping("/user")
@RequiredArgsConstructor
public class UserController {
    private final UserService userService;

    @Operation(summary = "회원가입", description = "AES로 암호화된 소셜 토큰을 검증한 후, 신규 유저로 등록합니다.")
    @PostMapping("/signup")
    public ApiResponse<?> signUp(@RequestBody UserRequestDTO.SignUp requestDto){
        return ApiResponse.onSuccess(userService.signUp(requestDto));
    }

    @Operation(summary = "로그인", description = "저장된 Refresh Token이 아직 유효한 경우, 로그인 처리합니다.")
    @GetMapping("/login")
    public ApiResponse<?> login(@RequestHeader("Authorization") String refreshToken){
        return userService.login(refreshToken);
    }

    @Operation(summary = "닉네임 중복 체크", description = "닉네임 중복 여부를 검사합니다.")
    @GetMapping("/signup/verification")
    public ApiResponse<?> verifyNickname(@RequestParam String nickname){
        return userService.verifyNickname(nickname);
    }

    @Operation(summary = "유저명 검색", description = "지도 초대를 위해 유저 닉네임을 검색합니다.")
    @GetMapping("/search?nickname={nickname}")
    public ApiResponse<?> searchUsers(@RequestParam String nickname){
        return ApiResponse.onSuccess(userService.searchUsers(nickname));
    }
}