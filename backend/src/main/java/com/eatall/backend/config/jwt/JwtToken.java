package com.eatall.backend.config.jwt;

import lombok.Builder;
import lombok.Data;
import lombok.Getter;

import java.util.Date;

@Data
@Builder
@Getter
public class JwtToken {
    private String accessToken;
    private String refreshToken;
    private Date accessTokenExpireAt;
    private Date refreshTokenExpireAt;
}