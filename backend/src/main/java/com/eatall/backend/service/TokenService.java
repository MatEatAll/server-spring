package com.eatall.backend.service;

import com.eatall.backend.apiPayload.code.status.ErrorStatus;
import com.eatall.backend.apiPayload.exception.handler.TokenExceptionHandler;
import com.eatall.backend.apiPayload.exception.handler.UserExceptionHandler;
import com.eatall.backend.config.jwt.JwtToken;
import com.eatall.backend.config.jwt.JwtTokenProvider;
import com.eatall.backend.config.redis.RedisKeyPrefix;
import com.eatall.backend.config.redis.RedisTtlProperties;
import com.eatall.backend.config.redis.RedisUtil;
import com.eatall.backend.config.crypto.RSAKeyManager;
import com.eatall.backend.domain.entity.User;
import com.eatall.backend.domain.enums.RoleType;
import com.eatall.backend.repository.UserRepository;
import com.eatall.backend.web.dto.tokendto.TokenRequestDTO;
import com.eatall.backend.web.dto.tokendto.TokenResponseDTO;
import lombok.*;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.security.*;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

@Slf4j
@Service
@RequiredArgsConstructor
public class TokenService {

    private final RSAKeyManager rsaKeyManager;
    private final RedisUtil redisUtil;
    private final JwtTokenProvider jwtTokenProvider;
    private final UserService userService;

    private final UserRepository userRepository;
    private final RedisTtlProperties redisTtlProperties;

    public TokenResponseDTO.PublicKeyResponseDTO issuePublicKey(){
        KeyPair keyPair = rsaKeyManager.generateRsaKeyPair();

        String publicKey = rsaKeyManager.encodePublicKeyToBase64(keyPair.getPublic());
        String privateKey = rsaKeyManager.encodePrivateKeyToBase64(keyPair.getPrivate());

        String sessionId = UUID.randomUUID().toString();
        String redisKey = RedisKeyPrefix.RSA_PRIVATE.with(sessionId);

        long ttl = redisTtlProperties.getPublicKeyMins();
        redisUtil.set(redisKey, privateKey, ttl, TimeUnit.MINUTES);

        return TokenResponseDTO.PublicKeyResponseDTO
                .builder()
                .publicKey(publicKey)
                .sessionId(sessionId)
                .build();
    }

    public TokenResponseDTO.Reissue reissueServiceToken(TokenRequestDTO.Reissue requestDto){
        String refreshToken = requestDto.getRefreshToken();

        // 리프레시 토큰 유효성 검증
        if(!jwtTokenProvider.validateToken(refreshToken)){
            throw new TokenExceptionHandler(ErrorStatus.REFRESH_TOKEN_EXPIRED);
        }

        log.debug("refresh 토큰은 {}입니다",refreshToken);

        // RefreshToken에서 userId 추출
        Long userId = jwtTokenProvider.extractUserIdFromRefreshToken(refreshToken);

        log.info("추출된 유저 id는 {}입니다", userId);

        // Redis에 저장된 refreshToken과 비교
        String redisKey = RedisKeyPrefix.REFRESH_TOKEN.with(userId.toString());
        String savedRefreshToken = redisUtil.get(redisKey);

        if (savedRefreshToken == null || !savedRefreshToken.equals(refreshToken)) {
            throw new RuntimeException("유효하지 않은 Refresh Token입니다.");
        }

        if(savedRefreshToken == null){
            throw new TokenExceptionHandler(ErrorStatus.REFRESH_TOKEN_NOT_EXISTS);
        }else if(!savedRefreshToken.equals(refreshToken)){
            throw new TokenExceptionHandler(ErrorStatus.REFRESH_TOKEN_NOT_MATCH);
        }

        //새로운 토큰 발급
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new UserExceptionHandler(ErrorStatus.USER_NOT_EXISTS));

//        List<UserAuthority> authorities = user.getUserAuthorities();
//
//        List<String> roles = authorities.stream()
//                .map(ua -> ua.getAuthority().getRoleName().name())
//                .toList();

        JwtToken jwtToken = jwtTokenProvider.generateToken(userId, List.of(RoleType.ROLE_USER.name()));

        // 4. Redis에 RefreshToken 업데이트
        long ttl = redisTtlProperties.getRefreshTokenDays();
        redisUtil.set(redisKey, jwtToken.getRefreshToken(), ttl, TimeUnit.DAYS);

        return TokenResponseDTO.Reissue.builder()
                .accessToken(jwtToken.getAccessToken())
                .refreshToken(jwtToken.getRefreshToken())
                .accessTokenExpireAt(jwtToken.getAccessTokenExpireAt())
                .refreshTokenExpireAt(jwtToken.getRefreshTokenExpireAt())
                .build();
    }

    public void logout(String accessToken) {
        // 1. Access Token 검증
        if (!jwtTokenProvider.validateToken(accessToken)) {
            throw new TokenExceptionHandler(ErrorStatus._UNAUTHORIZED);
        }

        // 2. Access Token에서 User ID 추출
        Long userId = jwtTokenProvider.extractUserIdFromAccessToken("Bearer " + accessToken);

        // 3. Redis에서 해당 User ID의 Refresh Token 삭제
        String redisKey = RedisKeyPrefix.REFRESH_TOKEN.with(userId.toString());
        if (redisUtil.hasKey(redisKey)) {
            redisUtil.delete(redisKey);
        }

        // 4. 해당 Access Token 유효시간 가지고 와서 블랙리스트로 저장
        Long expiration = jwtTokenProvider.getExpiration(accessToken);
        String blacklistKey = RedisKeyPrefix.LOGOUT.with(accessToken);

        redisUtil.set(blacklistKey, "logout", expiration, TimeUnit.MILLISECONDS);
        userService.clearFcmToken(userId);

        log.info("[TokenService - logout] 로그아웃 성공: userId={}, accessToken={}", userId, accessToken);
    }
}
