package com.eatall.backend.web.controller;

import com.eatall.backend.apiPayload.ApiResponse;
import com.eatall.backend.config.auth.AuthenticationUtil;
import com.eatall.backend.config.jwt.JwtTokenProvider;
import com.eatall.backend.service.MapService;
import com.eatall.backend.web.dto.mapdto.MapRequestDTO;
import com.eatall.backend.web.dto.mapdto.MapResponseDTO;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.*;
@Tag(name = "Map", description = "지도 관련 API")
@Slf4j
@RestController
@RequestMapping("/api/map")
@RequiredArgsConstructor
public class MapController {
    private final MapService mapService;
    private final JwtTokenProvider jwtTokenProvider;

    @Operation(
            summary = "지도 생성",
            description = "지도 제목, 설명, 그룹 카테고리, 장소 카테고리, 기본 멤버 권한을 입력받아 해당 유저의 지도를 생성합니다."
    )
    @PostMapping
    public ApiResponse<MapResponseDTO.Create> createMap(
            @RequestBody MapRequestDTO.Create requestDto) {
        return ApiResponse.onSuccess(mapService.createMap(requestDto));
    }
}
