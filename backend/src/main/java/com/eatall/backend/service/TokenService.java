package com.eatall.backend.service;

import com.eatall.backend.config.jwt.JwtGenerator;
import com.eatall.backend.config.jwt.JwtToken;
import com.eatall.backend.config.jwt.JwtTokenProvider;
import com.eatall.backend.config.redis.RedisKeyPrefix;
import com.eatall.backend.config.redis.RedisUtil;
import com.eatall.backend.config.crypto.RSAKeyManager;
import com.eatall.backend.web.dto.tokendto.TokenRequestDTO;
import com.eatall.backend.web.dto.tokendto.TokenResponseDTO;
import lombok.*;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.security.*;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

@Slf4j
@Service
@RequiredArgsConstructor
public class TokenService {

    private final RSAKeyManager rsaKeyManager;
    private final RedisUtil redisUtil;
    private final JwtGenerator jwtGenerator;
    private final JwtTokenProvider jwtTokenProvider;

    public TokenResponseDTO.PublicKeyResponseDTO issuePublicKey(){
        KeyPair keyPair = rsaKeyManager.generateRsaKeyPair();

        String publicKey = rsaKeyManager.encodePublicKeyToBase64(keyPair.getPublic());
        String privateKey = rsaKeyManager.encodePrivateKeyToBase64(keyPair.getPrivate());

        String sessionId = UUID.randomUUID().toString();

        String redisKey = RedisKeyPrefix.RSA_PRIVATE.with(sessionId);

        redisUtil.set(redisKey, privateKey, 2L, TimeUnit.MINUTES);

        return TokenResponseDTO.PublicKeyResponseDTO
                .builder()
                .publicKey(publicKey)
                .sessionId(sessionId)
                .build();
    }

    public TokenResponseDTO.ReissueResponseDTO reissueServiceToken(TokenRequestDTO.ReissueRequestDTO requestDto){
        String accessToken = requestDto.getAccessToken();
        String refreshToken = requestDto.getRefreshToken();

        // 1. AccessToken에서 userId 추출
        Long userId = jwtTokenProvider.extractUserId(accessToken);
        log.info("추출된 유저 id는 {}입니다", userId);

        // 2. Redis에서 저장된 refreshToken과 비교
        String redisKey = RedisKeyPrefix.REFRESH_TOKEN.with(userId.toString());
        String savedRefreshToken = redisUtil.get(redisKey);

        if (savedRefreshToken == null || !savedRefreshToken.equals(refreshToken)) {
            throw new RuntimeException("유효하지 않은 Refresh Token입니다.");
        }

        // 3. 새로운 토큰 발급
        JwtToken jwtToken = jwtGenerator.generateToken(userId);

        // 4. Redis에 RefreshToken 업데이트(7일로 설정)
        redisUtil.set(redisKey, jwtToken.getRefreshToken(), 7L, TimeUnit.DAYS);

        return TokenResponseDTO.ReissueResponseDTO.builder()
                .accessToken(jwtToken.getAccessToken())
                .refreshToken(jwtToken.getRefreshToken())
                .accessTokenExpireAt(jwtToken.getAccessTokenExpireAt())
                .refreshTokenExpireAt(jwtToken.getRefreshTokenExpireAt())
                .build();
    }
}
