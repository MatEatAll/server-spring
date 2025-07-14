package com.eatall.backend.web.controller;

import com.eatall.backend.apiPayload.ApiResponse;
import com.eatall.backend.apiPayload.code.status.SuccessStatus;
import com.eatall.backend.service.UserService;
import com.eatall.backend.web.dto.userdto.UserRequestDTO;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.*;

@Tag(name = "User", description = "유저 관련 API")
@Slf4j
@RestController
@RequestMapping("/api/user")
@RequiredArgsConstructor
public class UserController {
    private final UserService userService;

    @Operation(summary = "인증처리", description = "이미 등록된 유저라면 로그인 처리, 등록되지 않은 유저라면 회원가입 처리를 합니다")
    @PostMapping("/authorize")
    public ApiResponse<?> processUser(
            @Valid @RequestBody UserRequestDTO.AuthenticationStubDTO requestDto){

        return ApiResponse.onSuccess(userService.processUser(requestDto));
    }

    @Operation(summary = "닉네임 중복 체크", description = "닉네임 중복 여부를 검사합니다.")
    @GetMapping("/verification")
    public ApiResponse<?> verifyNickname(@RequestParam String nickname){
        userService.verifyNickname(nickname);
        return ApiResponse.onSuccess(SuccessStatus._OK);
    }

    @Operation(summary = "유저명 검색", description = "지도 초대를 위해 유저 닉네임을 검색합니다.")
    @GetMapping("/search")
    public ApiResponse<?> searchUsers(@RequestParam String nickname){
        return ApiResponse.onSuccess(userService.searchUsers(nickname));
    }
}