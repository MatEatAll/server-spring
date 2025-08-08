package com.eatall.backend.converter;

import com.eatall.backend.config.jwt.JwtToken;
import com.eatall.backend.web.dto.adminDto.AdminResponseDTO;

public class AdminConverter {

    public static AdminResponseDTO.Login toLoginDTO(JwtToken jwtToken){
        return AdminResponseDTO.Login.builder()
                .accessToken(jwtToken.getAccessToken())
                .refreshToken(jwtToken.getRefreshToken())
                .accessTokenExpireAt(jwtToken.getAccessTokenExpireAt())
                .refreshTokenExpireAt(jwtToken.getRefreshTokenExpireAt())
                .build();
    }
}
