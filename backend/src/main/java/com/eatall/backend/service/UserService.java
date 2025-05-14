package com.eatall.backend.service;

import com.eatall.backend.apiPayload.ApiResponse;
import com.eatall.backend.apiPayload.code.status.ErrorStatus;
import com.eatall.backend.apiPayload.code.status.SuccessStatus;
import com.eatall.backend.apiPayload.exception.handler.RedisExceptionHandler;
import com.eatall.backend.apiPayload.exception.handler.TokenExceptionHandler;
import com.eatall.backend.apiPayload.exception.handler.UserExceptionHandler;
import com.eatall.backend.config.jwt.JwtGenerator;
import com.eatall.backend.config.jwt.JwtToken;
import com.eatall.backend.config.jwt.JwtTokenProvider;
import com.eatall.backend.config.redis.RedisKeyPrefix;
import com.eatall.backend.config.redis.RedisUtil;
import com.eatall.backend.config.crypto.CryptoUtil;
import com.eatall.backend.config.crypto.RSAKeyManager;
import com.eatall.backend.domain.entity.User;
import com.eatall.backend.repository.UserRepository;
import com.eatall.backend.web.dto.socialdto.response.KakaoUserInfoDTO;
import com.eatall.backend.web.dto.userdto.UserRequestDTO;
import com.eatall.backend.web.dto.userdto.UserResponseDTO;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.security.PrivateKey;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class UserService {
    private final KakaoService kakaoService;
    private final UserRepository userRepository;

    private final RedisUtil redisUtil;
    private final RSAKeyManager rsaKeyManager;

    private final JwtGenerator jwtGenerator;
    private final JwtTokenProvider jwtTokenProvider;

    public UserResponseDTO.SignUp signUp(UserRequestDTO.SignUp requestDto)   {
        // 1. 세션 ID로 RSA 개인키 조회
        PrivateKey privateKey = rsaKeyManager.getPrivateKey(requestDto.getSessionId());
        log.info("RSA 개인키: {}", privateKey);

        // 2. RSA 개인키로 AES 키 복호화
        String aesKey = CryptoUtil.decryptAESKey(requestDto.getEncryptedAes(), privateKey);
        log.info("복호화된 AES키: {}", aesKey);

        // 3. AES 키로 소셜 access token 복호화
        String socialAccessToken = CryptoUtil.decryptSocialAccessToken(requestDto.getEncryptedToken(), aesKey);
        log.info("복호화된 소셜 액세스 토큰: {}", socialAccessToken);

        KakaoUserInfoDTO userInfo = kakaoService.getUserInfo(socialAccessToken);

        User user = User.builder()
                .email(userInfo.getEmail())
                .nickname(requestDto.getNickname())
                .profile_image(userInfo.getPicture())
                .provider(requestDto.getSocial_platform())
                .build();

        userRepository.save(user);

        log.info("회원가입 성공 - userId: {}, email: {}, nickname: {}", user.getId(), user.getEmail(), user.getNickname());

        //맛잇다 서비스 토큰 발급
        JwtToken jwtToken = jwtGenerator.generateToken(user.getId());

        //Redis refresh token 저장
        String redisKey = RedisKeyPrefix.REFRESH_TOKEN.with(user.getId().toString());
        redisUtil.set(redisKey, jwtToken.getRefreshToken(), 7L, TimeUnit.DAYS);

        return UserResponseDTO.SignUp.builder()
                .accessToken(jwtToken.getAccessToken())
                .refreshToken(jwtToken.getRefreshToken())
                .accessTokenExpireAt(jwtToken.getAccessTokenExpireAt())
                .refreshTokenExpireAt(jwtToken.getRefreshTokenExpireAt())
                .build();
    }

    public ApiResponse<?> login(String refreshToken){
        //토큰 유효성 검증(만료시간, 위변조 등등)
        if (!jwtTokenProvider.validateToken(refreshToken)) {
            throw new RedisExceptionHandler(ErrorStatus.REDIS_KEY_NOT_FOUND);
        }

        //사용자 ID 검출
        Long userId = jwtTokenProvider.extractUserId(refreshToken);

        //Redis에 저장된 refresh token 값과 일치하는지 비교
        String redisKey = RedisKeyPrefix.REFRESH_TOKEN.with(userId.toString());
        if (!refreshToken.equals(redisKey)) {
            throw new RedisExceptionHandler(ErrorStatus.REDIS_KEY_NOT_MATCH);
        }

        //토큰 만료되었다면 재발급 요청 필요
        if(jwtTokenProvider.isExpired(refreshToken)){
            throw new TokenExceptionHandler(ErrorStatus.REFRESH_TOKEN_EXPIRED);
        }

        //만료되지 않았다면 로그인 처리
        return ApiResponse.onSuccess(SuccessStatus.REFRESH_TOKEN_NOT_EXPIRED);
    }

    public ApiResponse<?> verifyNickname(String nickname){
        if(userRepository.existsByNickname(nickname)){
            throw new UserExceptionHandler(ErrorStatus.NICKNAME_ALREADY_EXISTS);
        }
        return ApiResponse.onSuccess(SuccessStatus.NICKNAME_NOT_EXISTS);
    }

    public UserResponseDTO.Search searchUsers(String nickname){
        if (nickname == null || nickname.trim().isEmpty()) { //nickname이 공백이거나 아예 비어있는지 확인
            throw new UserExceptionHandler(ErrorStatus.INVALID_SEARCH_KEYWORD);
        }

        List<User> users = userRepository.searchByNickname(nickname);

        List<UserResponseDTO.Search.SearchUserInfo> userInfoList = users.stream()
                .map(user -> UserResponseDTO.Search.SearchUserInfo.builder()
                        .id(user.getId())
                        .nickname(user.getNickname())
                        .profileImage(user.getProfile_image())
                        .build())
                .collect(Collectors.toList());

        return UserResponseDTO.Search.builder()
                .userInfoList(userInfoList)
                .build();
    }
}
