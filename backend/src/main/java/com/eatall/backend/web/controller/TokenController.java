package com.eatall.backend.web.controller;

import com.eatall.backend.apiPayload.ApiResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.*;
import com.eatall.backend.service.TokenService;

@Slf4j
@RestController
@RequestMapping("/token")
@RequiredArgsConstructor
public class TokenController {
    private final TokenService tokenService;

    /*
    * 공개키 발급 API
    * */
    @GetMapping("/public-key")
    public ApiResponse<?> getPublicKey( ){
        return ApiResponse.onSuccess(tokenService.issuePublicKey());
    }
}
