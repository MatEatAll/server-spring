package com.eatall.backend.web.controller;

import com.eatall.backend.apiPayload.ApiResponse;
import com.eatall.backend.config.jwt.JwtTokenProvider;
import com.eatall.backend.service.MapService;
import com.eatall.backend.web.dto.mapdto.MapRequestDTO;
import com.eatall.backend.web.dto.mapdto.MapResponseDTO;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.*;

@Slf4j
@RestController
@RequestMapping("/map")
@RequiredArgsConstructor
public class MapController {
    private final MapService mapService;
    private final JwtTokenProvider jwtTokenProvider;

    /*
    * 지도 생성 API
    * */
    @PostMapping
    public ApiResponse<MapResponseDTO.Create> createMap(@RequestHeader("Authorization") String accessToken,
                                                        @RequestBody MapRequestDTO.Create requestDto) {
        Long userId = jwtTokenProvider.extractUserId(accessToken);
        return ApiResponse.onSuccess(mapService.createMap(userId, requestDto));
    }
}
