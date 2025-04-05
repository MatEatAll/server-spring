package com.eatall.backend.web.controller;

import com.eatall.backend.apiPayload.ApiResponse;
import com.eatall.backend.service.UserService;
import com.eatall.backend.web.dto.userdto.UserRequestDTO;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.*;

@Slf4j
@RestController
@RequestMapping("/user")
@RequiredArgsConstructor
public class UserController {
    private final UserService userService;

    /*
    * 회원가입 API
    * */
    @PostMapping("/signup")
    public ApiResponse<?> signUp(@RequestBody UserRequestDTO.SignUp requestDto){
        return ApiResponse.onSuccess(userService.signUp(requestDto));
    }

    /*
    * 로그인 API
    * */
    @GetMapping("/login")
    public ApiResponse<?> login(@RequestHeader("Authorization") String refreshToken){
        return userService.login(refreshToken);
    }

    /*
    * 닉네임 중복 체크 API임
    * */
    @GetMapping("/signup/verification")
    public ApiResponse<?> verifyNickname(@RequestParam String nickname){
        return userService.verifyNickname(nickname);
    }
}