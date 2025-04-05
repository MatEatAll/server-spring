package com.eatall.backend.config.jwt;

import lombok.Builder;
import lombok.Data;
import lombok.Getter;

@Data
@Builder
@Getter
public class JwtToken {
    private String grantType;
    private String accessToken;
    private String refreshToken;
    private long accessTokenExpireAt;
    private long refreshTokenExpireAt;
}